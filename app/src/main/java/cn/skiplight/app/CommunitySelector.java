package cn.skiplight.app;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A deliberately small compiler for the literal, one-node subset of GKD selectors.
 * It never evaluates a remote expression, regex, node traversal, action or coordinate.
 */
final class CommunitySelector {
    private static final int MAGIC = 0x43533131;
    private static final String PREFIX = "CS1:";
    private static final int MAX_SELECTOR = 768;
    private static final int MAX_BRANCHES = 32;
    private static final int MAX_TESTS = 20;
    private static final int MAX_ACTIVITIES = 32;
    private static final int MAX_ENCODED = 4096;
    private static final int MAX_CACHE = 512;

    private static final byte TEXT_EQ = 1;
    private static final byte TEXT_CONTAINS = 2;
    private static final byte TEXT_PREFIX = 3;
    private static final byte TEXT_SUFFIX = 4;
    private static final byte DESC_EQ = 5;
    private static final byte DESC_CONTAINS = 6;
    private static final byte DESC_PREFIX = 7;
    private static final byte DESC_SUFFIX = 8;
    private static final byte VID_EQ = 9;
    private static final byte TEXT_LEN_LT = 10;
    private static final byte TEXT_LEN_LE = 11;
    private static final byte WIDTH_LT = 12;
    private static final byte WIDTH_LE = 13;
    private static final byte HEIGHT_LT = 14;
    private static final byte HEIGHT_LE = 15;
    private static final byte CLICKABLE = 16;
    private static final byte VISIBLE = 17;
    private static final byte CLASS = 18;
    private static final Pattern PACKAGE = Pattern.compile(
            "[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+");
    private static final Pattern RESOURCE = Pattern.compile("[A-Za-z0-9_]{1,72}");
    private static final Pattern CLASS_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_.$]{0,90}");
    private static final Pattern INTEGER = Pattern.compile("[0-9]{1,4}");
    private static final Map<String, Compiled> CACHE =
            new LinkedHashMap<String, Compiled>(64, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, Compiled> eldest) {
                    return size() > MAX_CACHE;
                }
            };

    private CommunitySelector() {}

    static Set<String> compile(JsonObject rule, String packageName) {
        if (rule == null || !safePackage(packageName)) return Collections.emptySet();
        if (!ruleFieldsSafe(rule)) return Collections.emptySet();
        if (rule.has("enable") && !bool(rule.get("enable"), true)) return Collections.emptySet();
        if (rule.has("fastQuery") && !bool(rule.get("fastQuery"), false))
            return Collections.emptySet();

        List<String> activityIds = strings(rule.get("activityIds"), MAX_ACTIVITIES);
        List<String> excludedActivityIds = strings(rule.get("excludeActivityIds"), MAX_ACTIVITIES);
        if (activityIds == null || excludedActivityIds == null
                || !activitiesSafe(packageName, activityIds)
                || !activitiesSafe(packageName, excludedActivityIds)) return Collections.emptySet();

        JsonElement rawMatches = rule.has("matches") ? rule.get("matches") : rule.get("anyMatches");
        if (rawMatches == null) return Collections.emptySet();
        List<String> selectors = selectorStrings(rawMatches, rule.has("anyMatches"));
        if (selectors == null || selectors.isEmpty()) return Collections.emptySet();
        // An exclusion may refer to another node or a whole-page relationship.
        // This compiler only accepts positive, single-node selectors.
        if (rule.has("excludeMatches")) return Collections.emptySet();

        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String selector : selectors) {
            List<List<Predicate>> branches = parseSelector(selector);
            if (branches == null) continue; // Unsupported OR branches never broaden another branch.
            for (List<Predicate> branch : branches) {
                if (!predicatesSafe(branch)) continue;
                try {
                    Compiled item = new Compiled(packageName, activityIds,
                            excludedActivityIds, branch);
                    String encoded = PREFIX + Base64.getUrlEncoder().withoutPadding()
                            .encodeToString(serialize(item));
                    if (encoded.length() <= MAX_ENCODED && result.size() < MAX_BRANCHES) {
                        cache(encoded, item);
                        result.add(encoded);
                    }
                } catch (IOException invalid) {
                    return Collections.emptySet();
                }
            }
        }
        return Collections.unmodifiableSet(result);
    }

    static boolean valid(String encoded) {
        if (encoded == null || encoded.length() < PREFIX.length() + 8
                || encoded.length() > MAX_ENCODED || !encoded.startsWith(PREFIX)) return false;
        if (cached(encoded) != null) return true;
        try {
            Compiled parsed = deserialize(decode(encoded));
            cache(encoded, parsed);
            return true;
        } catch (IllegalArgumentException | IOException invalid) {
            return false;
        }
    }

    static boolean matches(String encoded, String packageName, String page, String viewId,
                           String text, String description, int width, int height,
                           boolean clickable, String className) {
        if (encoded == null || packageName == null || page == null || viewId == null
                || text == null || description == null || className == null
                || width <= 0 || height <= 0 || width >= 500 || height >= 300
                || encoded.length() > MAX_ENCODED) return false;
        Compiled rule = cached(encoded);
        if (rule == null) {
            if (!valid(encoded)) return false;
            rule = cached(encoded);
        }
        if (rule == null || !rule.packageName.equals(packageName)||Policy.riskyPage(page)
                || RuleBook.excluded(packageName,page)|| !activityMatches(rule, page)) return false;

        String safeText = Policy.compact(text);
        String safeDescription = Policy.compact(description);
        boolean named = LessonPoint.bare(text, description)
                || RuleBook.literalAd(text, description)
                || (Policy.ticking(text) && Policy.skip(text, false)
                    && (safeDescription.isEmpty() || safeDescription.equals(safeText)));
        boolean english = safeText.equals("skipad") || safeText.equals("skip");
        if(!named&&!(english&&(safeDescription.isEmpty()||safeDescription.equals(safeText))))return false;

        ViewFacts facts = new ViewFacts(viewId, text, description, width, height,
                clickable, className);
        return matchesAll(rule.positive, facts);
    }

    private static synchronized Compiled cached(String key) {
        return CACHE.get(key);
    }

    private static synchronized void cache(String key, Compiled value) {
        CACHE.put(key, value);
    }



    private static boolean ruleFieldsSafe(JsonObject rule) {
        Set<String> allowed = new HashSet<>();
        Collections.addAll(allowed, "key", "name", "desc", "fastQuery", "matches",
                "anyMatches", "activityIds", "excludeActivityIds",
                "enable", "snapshotUrls", "exampleUrls", "excludeSnapshotUrls", "order");
        if (!allowed.containsAll(rule.keySet()) || rule.has("excludeMatches")
                || rule.has("matches") == rule.has("anyMatches")) return false;
        for (String flag : new String[]{"fastQuery", "enable"}) {
            if (rule.has(flag) && !rule.get(flag).isJsonPrimitive()
                    || rule.has(flag) && !rule.getAsJsonPrimitive(flag).isBoolean()) return false;
        }
        return true;
    }

    private static boolean bool(JsonElement value, boolean fallback) {
        return value == null ? fallback
                : value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
                && value.getAsBoolean();
    }

    private static List<String> strings(JsonElement value, int maximum) {
        if (value == null) return Collections.emptyList();
        List<String> result = new ArrayList<>();
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            result.add(value.getAsString());
        } else if (value.isJsonArray()) {
            JsonArray array = value.getAsJsonArray();
            if (array.size() > maximum) return null;
            for (JsonElement element : array) {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) return null;
                result.add(element.getAsString());
            }
        } else {
            return null;
        }
        if (result.size() > maximum) return null;
        for (String item : result) if (item.length() > MAX_SELECTOR || item.isEmpty()) return null;
        return result;
    }

    private static List<String> selectorStrings(JsonElement value, boolean anyMatches) {
        if (value == null) return null;
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            String selector=value.getAsString();
            return selector.length()<=MAX_SELECTOR?Collections.singletonList(selector):null;
        }
        if (!value.isJsonArray()) return null;
        JsonArray array=value.getAsJsonArray();
        // A matches array can mean a sequence of conditions. Only anyMatches
        // explicitly denotes alternatives; reject an ambiguous multi-item array.
        if (!anyMatches && array.size()!=1) return null;
        if (array.isEmpty() || array.size()>MAX_BRANCHES) return null;
        List<String> result=new ArrayList<>();
        for(JsonElement item:array){
            if(!item.isJsonPrimitive()||!item.getAsJsonPrimitive().isString())return null;
            String selector=item.getAsString();
            if(selector.isEmpty()||selector.length()>MAX_SELECTOR)return null;
            result.add(selector);
        }
        return result;
    }

    private static boolean safePackage(String pkg) {
        return pkg != null && pkg.length() <= 160 && PACKAGE.matcher(pkg).matches()
                && !pkg.startsWith("cn.skiplight.");
    }

    private static boolean activitiesSafe(String pkg, List<String> ids) {
        for (String id : ids) {
            if (id.isEmpty() || id.length() > 180 || id.contains("*")
                    || id.contains("?") || id.contains("/")) return false;
            String full = id.startsWith(".") ? pkg + id : id;
            if (!full.startsWith(pkg + ".") || !full.matches("[A-Za-z][A-Za-z0-9_.$]*")) return false;
        }
        return true;
    }

    private static boolean activityMatches(Compiled rule, String page) {
        if (!rule.excludedActivities.isEmpty()) {
            for (String id : rule.excludedActivities) if (activityIdMatches(rule.packageName, id, page)) return false;
        }
        if (rule.activities.isEmpty()) return true;
        for (String id : rule.activities) if (activityIdMatches(rule.packageName, id, page)) return true;
        return false;
    }

    private static boolean activityIdMatches(String pkg, String id, String page) {
        String full = id.startsWith(".") ? pkg + id : id;
        return page.equals(full);
    }

    private static List<List<Predicate>> parseSelector(String selector) {
        if (selector == null || selector.length() > MAX_SELECTOR) return null;
        String value = stripOuter(selector.trim());
        List<String> union = splitTop(value, "||");
        if (union == null) return null;
        if (union.size() > 1) {
            List<List<Predicate>> result = new ArrayList<>();
            for (String branch : union) {
                List<List<Predicate>> parsed = parseSelector(branch);
                if (parsed == null) continue; // Keep only complete, independently safe OR branches.
                if (result.size() + parsed.size() > MAX_BRANCHES) return null;
                result.addAll(parsed);
            }
            return result.isEmpty() ? null : result;
        }
        if (value.isEmpty()) return null;
        boolean clickable = false;
        if (value.startsWith("@")) {
            clickable = true;
            value = value.substring(1).trim();
        }
        if (value.indexOf('@') >= 0 || unsafeSyntax(value)) return null;

        List<Predicate> prefix = new ArrayList<>();
        int firstBracket = findOutsideQuote(value, '[');
        String classPrefix;
        if (firstBracket < 0) {
            classPrefix = value.trim();
            if (classPrefix.isEmpty()) return null;
            value = "";
        } else {
            classPrefix = value.substring(0, firstBracket).trim();
            value = value.substring(firstBracket);
        }
        if (!classPrefix.isEmpty()) {
            if (!CLASS_NAME.matcher(classPrefix).matches()) return null;
            String classSimple = classPrefix.substring(classPrefix.lastIndexOf('.') + 1);
            if (!isKnownClass(classSimple)) return null;
            prefix.add(new Predicate(CLASS, classSimple));
        }
        if (clickable) prefix.add(new Predicate(CLICKABLE, "true"));
        if (prefix.isEmpty() && value.isEmpty()) return null;

        List<List<Predicate>> alternatives = new ArrayList<>();
        alternatives.add(prefix);
        int offset = 0;
        while (offset < value.length()) {
            while (offset < value.length() && Character.isWhitespace(value.charAt(offset))) offset++;
            if (offset == value.length()) break;
            if (value.charAt(offset) != '[') return null;
            int close = bracketClose(value, offset);
            if (close < 0) return null;
            List<List<Predicate>> inside = parseBracket(value.substring(offset + 1, close));
            if (inside == null || inside.isEmpty()) return null;
            alternatives = cross(alternatives, inside);
            if (alternatives == null || alternatives.size() > MAX_BRANCHES) return null;
            offset = close + 1;
        }
        List<List<Predicate>> compacted = new ArrayList<>();
        for (List<Predicate> branch : alternatives) {
            if (branch.size() > MAX_TESTS || !predicatesSafe(branch)) continue;
            compacted.add(deduplicate(branch));
        }
        return compacted.isEmpty() ? null : compacted;
    }

    private static List<List<Predicate>> parseBracket(String body) {
        if (body.isEmpty() || body.length() > 240 || body.contains("[") || body.contains("]")) return null;
        List<String> alternatives = splitTop(body, "||");
        if (alternatives == null || alternatives.isEmpty() || alternatives.size() > MAX_BRANCHES) return null;
        List<List<Predicate>> result = new ArrayList<>();
        for (String alternative : alternatives) {
            List<String> parts = splitTop(stripOuter(alternative.trim()), "&&");
            if (parts == null || parts.isEmpty() || parts.size() > MAX_TESTS) return null;
            List<Predicate> branch = new ArrayList<>();
            boolean supported = true;
            for (String part : parts) {
                Predicate predicate = parsePredicate(stripOuter(part.trim()));
                if (predicate == null) { supported = false; break; }
                branch.add(predicate);
            }
            if (supported) result.add(deduplicate(branch));
        }
        return result.isEmpty() ? null : result;
    }

    private static Predicate parsePredicate(String atom) {
        Matcher m;
        if ((m = Pattern.compile("(text|desc)(\\*|\\^|\\$)?=\"([A-Za-z0-9_\\u4e00-\\u9fff ]{1,32})\"")
                .matcher(atom)).matches()) {
            byte kind;
            if (m.group(1).equals("text")) kind = textKind(m.group(2));
            else kind = descKind(m.group(2));
            if (kind == 0 || !relevantLiteral(m.group(3))) return null;
            return new Predicate(kind, m.group(3));
        }
        if ((m = Pattern.compile("vid=\"([A-Za-z0-9_]{1,72})\"").matcher(atom)).matches())
            return new Predicate(VID_EQ, m.group(1));
        if ((m = Pattern.compile("text\\.length(<=|<)([0-9]{1,2})").matcher(atom)).matches()) {
            int limit = Integer.parseInt(m.group(2));
            if (limit == 0 || limit > 10) return null;
            return new Predicate(m.group(1).equals("<") ? TEXT_LEN_LT : TEXT_LEN_LE, m.group(2));
        }
        if ((m = Pattern.compile("(width|height)(<=|<)([0-9]{1,3})").matcher(atom)).matches()) {
            int limit = Integer.parseInt(m.group(3));
            if (limit == 0) return null;
            if (m.group(1).equals("width")) {
                if (limit > 500) return null;
                return new Predicate(m.group(2).equals("<") ? WIDTH_LT : WIDTH_LE, m.group(3));
            }
            if (limit > 300) return null;
            return new Predicate(m.group(2).equals("<") ? HEIGHT_LT : HEIGHT_LE, m.group(3));
        }
        if (atom.equals("clickable=true")) return new Predicate(CLICKABLE, "true");
        if (atom.equals("visibleToUser=true")) return new Predicate(VISIBLE, "true");
        return null;
    }

    private static byte textKind(String op) {
        if (op == null || op.isEmpty()) return TEXT_EQ;
        if (op.equals("*")) return TEXT_CONTAINS;
        if (op.equals("^")) return TEXT_PREFIX;
        if (op.equals("$")) return TEXT_SUFFIX;
        return 0;
    }

    private static byte descKind(String op) {
        if (op == null || op.isEmpty()) return DESC_EQ;
        if (op.equals("*")) return DESC_CONTAINS;
        if (op.equals("^")) return DESC_PREFIX;
        if (op.equals("$")) return DESC_SUFFIX;
        return 0;
    }

    private static boolean relevantLiteral(String value) {
        String compact = value.replaceAll("\\s+", "");
        return compact.contains("跳过") || compact.contains("跳過")
                || compact.toLowerCase(Locale.ROOT).contains("skip");
    }



    private static boolean predicatesSafe(List<Predicate> predicates) {
        boolean hasUseful = false;
        // Scene always verifies isVisibleToUser, even for rules omitting the flag.
        for (Predicate p : predicates) {
            if (p.kind < TEXT_EQ || p.kind > CLASS) return false;
            if (isLabel(p.kind) && relevantLiteral(p.value)) hasUseful = true;
            if (p.kind == VID_EQ) {
                String key=p.value.toLowerCase(Locale.ROOT);
                if(!RESOURCE.matcher(p.value).matches()||!key.contains("skip")||key.contains("intro")
                        ||key.contains("guide")||key.contains("reward")||key.contains("video")
                        ||key.contains("tutorial"))return false;
                hasUseful=true;
            }
            if ((p.kind == TEXT_EQ || p.kind == TEXT_CONTAINS || p.kind == TEXT_PREFIX
                    || p.kind == TEXT_SUFFIX || p.kind == DESC_EQ || p.kind == DESC_CONTAINS
                    || p.kind == DESC_PREFIX || p.kind == DESC_SUFFIX) && !relevantLiteral(p.value)) return false;
            if (p.kind == WIDTH_LT || p.kind == WIDTH_LE) {
                if (Integer.parseInt(p.value) > 500) return false;
            }
            if (p.kind == HEIGHT_LT || p.kind == HEIGHT_LE) {
                if (Integer.parseInt(p.value) > 300) return false;
            }
            if ((p.kind == TEXT_LEN_LT || p.kind == TEXT_LEN_LE)
                    && Integer.parseInt(p.value) > 10) return false;
        }
        return hasUseful;
    }

    private static boolean isLabel(byte kind) {
        return kind >= TEXT_EQ && kind <= DESC_SUFFIX;
    }

    private static boolean isKnownClass(String cls) {
        return cls.equals("View") || cls.equals("TextView") || cls.equals("Button")
                || cls.equals("ImageView") || cls.equals("ImageButton")
                || cls.equals("AppCompatTextView") || cls.equals("AppCompatButton");
    }

    private static List<Predicate> deduplicate(List<Predicate> source) {
        LinkedHashSet<Predicate> result = new LinkedHashSet<>(source);
        return new ArrayList<>(result);
    }

    private static List<List<Predicate>> cross(List<List<Predicate>> left, List<List<Predicate>> right) {
        if ((long) left.size() * right.size() > MAX_BRANCHES) return null;
        List<List<Predicate>> result = new ArrayList<>();
        for (List<Predicate> a : left) for (List<Predicate> b : right) {
            List<Predicate> joined = new ArrayList<>(a);
            joined.addAll(b);
            if (joined.size() > MAX_TESTS) continue;
            result.add(deduplicate(joined));
        }
        return result;
    }

    private static List<String> splitTop(String source, String delimiter) {
        List<String> result = new ArrayList<>();
        int square = 0, round = 0, start = 0;
        char quote = 0;
        boolean escape = false;
        for (int i = 0; i < source.length(); i++) {
            char ch = source.charAt(i);
            if (quote != 0) {
                if (escape) escape = false;
                else if (ch == '\\') escape = true;
                else if (ch == quote) quote = 0;
                continue;
            }
            if (ch == '"' || ch == '\'') { quote = ch; continue; }
            if (ch == '[') square++;
            else if (ch == ']') { if (--square < 0) return null; }
            else if (ch == '(') round++;
            else if (ch == ')') { if (--round < 0) return null; }
            if (square == 0 && round == 0 && source.startsWith(delimiter, i)) {
                result.add(source.substring(start, i));
                start = i + delimiter.length();
                i += delimiter.length() - 1;
            }
        }
        if (quote != 0 || square != 0 || round != 0) return null;
        result.add(source.substring(start));
        return result;
    }

    private static String stripOuter(String source) {
        String result = source.trim();
        while (result.length() >= 2 && result.charAt(0) == '(' && wrapsWhole(result))
            result = result.substring(1, result.length() - 1).trim();
        return result;
    }

    private static boolean wrapsWhole(String value) {
        int depth = 0;
        char quote = 0;
        boolean escape = false;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (quote != 0) {
                if (escape) escape = false;
                else if (ch == '\\') escape = true;
                else if (ch == quote) quote = 0;
                continue;
            }
            if (ch == '"' || ch == '\'') quote = ch;
            else if (ch == '(') depth++;
            else if (ch == ')' && --depth == 0) return i == value.length() - 1;
        }
        return false;
    }

    private static int findOutsideQuote(String source, char target) {
        char quote = 0;
        boolean escape = false;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (quote != 0) {
                if (escape) escape = false;
                else if (c == '\\') escape = true;
                else if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == target) {
                return i;
            }
        }
        return -1;
    }

    private static int bracketClose(String source, int open) {
        char quote = 0;
        boolean escape = false;
        for (int i = open + 1; i < source.length(); i++) {
            char c = source.charAt(i);
            if (quote != 0) {
                if (escape) escape = false;
                else if (c == '\\') escape = true;
                else if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '[') {
                return -1;
            } else if (c == ']') {
                return i;
            }
        }
        return -1;
    }

    private static boolean unsafeSyntax(String source) {
        if (source.contains("@") || source.contains("!") || source.contains("+")
                || source.contains("-") || source.indexOf('>') >= 0 || source.indexOf('<') >= 0
                && !source.contains("[")) return true;
        // Relationship operators outside quoted bracket text are unsupported.
        boolean in = false;
        char quote = 0;
        boolean escape = false;
        int depth = 0;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (quote != 0) {
                if (escape) escape = false;
                else if (c == '\\') escape = true;
                else if (c == quote) quote = 0;
                continue;
            }
            if (c == '"' || c == '\'') quote = c;
            else if (c == '[') depth++;
            else if (c == ']') depth--;
            else if (depth == 0 && !Character.isWhitespace(c) && c != '(' && c != ')'
                    && !(Character.isLetterOrDigit(c) || c == '.' || c == '_')) return true;
        }
        return false;
    }

    private static byte[] serialize(Compiled item) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(MAGIC);
        out.writeUTF(item.packageName);
        writeStrings(out, item.activities);
        writeStrings(out, item.excludedActivities);
        writePredicates(out, item.positive);
        out.flush();
        return bytes.toByteArray();
    }

    private static void writeStrings(DataOutputStream out, List<String> values) throws IOException {
        if (values.size() > MAX_ACTIVITIES) throw new IOException("Too many activities");
        out.writeByte(values.size());
        for (String value : values) out.writeUTF(value);
    }

    private static void writePredicates(DataOutputStream out, List<Predicate> values) throws IOException {
        if (values.size() > MAX_TESTS) throw new IOException("Too many predicates");
        out.writeByte(values.size());
        for (Predicate p : values) {
            out.writeByte(p.kind);
            out.writeUTF(p.value);
        }
    }

    private static byte[] decode(String value) {
        return Base64.getUrlDecoder().decode(value.substring(PREFIX.length()));
    }

    private static Compiled deserialize(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length > MAX_SELECTOR * 8) throw new IOException("Bad encoding size");
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
        if (in.readInt() != MAGIC) throw new IOException("Bad encoding");
        String pkg = in.readUTF();
        if (!safePackage(pkg)) throw new IOException("Bad package");
        List<String> activities = readStrings(in);
        List<String> excluded = readStrings(in);
        if (!activitiesSafe(pkg, activities) || !activitiesSafe(pkg, excluded)) throw new IOException("Bad activity");
        List<Predicate> positive = readPredicates(in);
        if (in.available() != 0 || positive.isEmpty() || !predicatesSafe(positive))
            throw new IOException("Bad predicates");
        return new Compiled(pkg, activities, excluded, positive);
    }

    private static List<String> readStrings(DataInputStream in) throws IOException {
        int count = in.readUnsignedByte();
        if (count > MAX_ACTIVITIES) throw new IOException("Too many strings");
        List<String> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String item = in.readUTF();
            if (item.isEmpty() || item.length() > 180) throw new IOException("Bad string");
            result.add(item);
        }
        return result;
    }

    private static List<Predicate> readPredicates(DataInputStream in) throws IOException {
        int count = in.readUnsignedByte();
        if (count > MAX_TESTS) throw new IOException("Too many predicates");
        List<Predicate> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            byte kind = in.readByte();
            String value = in.readUTF();
            if (value.length() > 72 || kind < TEXT_EQ || kind > CLASS) throw new IOException("Bad predicate");
            result.add(new Predicate(kind, value));
        }
        return deduplicate(result);
    }



    private static boolean matchesAll(List<Predicate> predicates, ViewFacts facts) {
        for (Predicate p : predicates) if (!p.matches(facts)) return false;
        return true;
    }

    private static final class ViewFacts {
        final String viewId, text, description, className;
        final int width, height;
        final boolean clickable;
        ViewFacts(String id, String text, String desc, int w, int h, boolean c, String cls) {
            viewId = id; this.text = text; description = desc;
            width = w; height = h; clickable = c; className = cls;
        }
    }

    private static final class Compiled {
        final String packageName;
        final List<String> activities, excludedActivities;
        final List<Predicate> positive;
        Compiled(String p, List<String> a, List<String> x, List<Predicate> pos) {
            packageName = p;
            activities = Collections.unmodifiableList(new ArrayList<>(a));
            excludedActivities = Collections.unmodifiableList(new ArrayList<>(x));
            positive = Collections.unmodifiableList(new ArrayList<>(pos));
        }
    }

    private static final class Predicate {
        final byte kind;
        final String value;
        Predicate(byte k, String v) { kind = k; value = v; }
        @Override public boolean equals(Object other) {
            return other instanceof Predicate && ((Predicate) other).kind == kind
                    && ((Predicate) other).value.equals(value);
        }
        @Override public int hashCode() { return kind * 31 + value.hashCode(); }
        boolean matches(ViewFacts f) {
            switch (kind) {
                case TEXT_EQ: return f.text.equals(value);
                case TEXT_CONTAINS: return f.text.contains(value);
                case TEXT_PREFIX: return f.text.startsWith(value);
                case TEXT_SUFFIX: return f.text.endsWith(value);
                case DESC_EQ: return f.description.equals(value);
                case DESC_CONTAINS: return f.description.contains(value);
                case DESC_PREFIX: return f.description.startsWith(value);
                case DESC_SUFFIX: return f.description.endsWith(value);
                case VID_EQ: return f.viewId.equals(value);
                case TEXT_LEN_LT: return f.text.length() < Integer.parseInt(value);
                case TEXT_LEN_LE: return f.text.length() <= Integer.parseInt(value);
                case WIDTH_LT: return f.width < Integer.parseInt(value);
                case WIDTH_LE: return f.width <= Integer.parseInt(value);
                case HEIGHT_LT: return f.height < Integer.parseInt(value);
                case HEIGHT_LE: return f.height <= Integer.parseInt(value);
                case CLICKABLE: return f.clickable;
                case VISIBLE: return true; // Callers pass only visible nodes.
                case CLASS:
                    return f.className.equals(value) || f.className.endsWith("." + value);
                default: return false;
            }
        }
    }
}
