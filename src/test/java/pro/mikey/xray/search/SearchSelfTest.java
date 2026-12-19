package pro.mikey.xray.search;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Standalone check for the search core. Run with:
 * javac -d out src/main/java/pro/mikey/xray/search/*.java src/test/java/pro/mikey/xray/search/SearchSelfTest.java
 * java -cp out pro.mikey.xray.search.SearchSelfTest src/main/resources/assets/xray/pinyin.txt
 */
public final class SearchSelfTest {
    private static int failures;

    public static void main(String[] args) throws Exception {
        PinyinTable table = new PinyinTable();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(args[0]), StandardCharsets.UTF_8))) {
            table.load(reader);
        }

        check("pinyin table loaded", table.size() > 20000, "entries=" + table.size());

        SearchEntry diamond = new SearchEntry("minecraft:diamond_ore", "钻石矿石", List.of("c:ores", "forge:ores/diamond"), table);
        SearchEntry gold = new SearchEntry("minecraft:gold_ore", "金矿石", List.of("c:ores", "forge:ores/gold"), table);
        SearchEntry stone = new SearchEntry("minecraft:stone", "石头", List.of("c:stones"), table);
        SearchEntry deepslate = new SearchEntry("mod:deepslate_diamond_ore", "深层钻石矿石", List.of("c:ores"), table);
        SearchEntry chongqing = new SearchEntry("mod:chongqing", "重庆", List.of(), table);

        check("pinyin of diamond ore", hasVariant(diamond, "zuanshikuangshi"), describe(diamond));
        check("initials of diamond ore", hasInitial(diamond, "zsks"), describe(diamond));
        check("mixed literal chinese", matches("钻石", diamond), "literal");
        check("pinyin prefix", matches("zuanshi", diamond), "prefix");
        check("initials only", matches("zsks", diamond), "initials");
        check("namespace filter", matches("@minecraft", diamond) && !matches("@mod", diamond), "namespace");
        check("tag filter", matches("#ores", diamond), "tag");
        check("tag with namespace", matches("#forge:ores/diamond", diamond), "tag");
        check("id filter", matches("id:deepslate", deepslate) && !matches("id:deepslate", diamond), "id");
        check("exclusion", !SearchQuery.parse("-stone").matches(stone) && SearchQuery.parse("-stone").matches(gold), "exclude");
        check("and tokens", matches("@minecraft gold", gold) && !matches("@minecraft gold", diamond), "and");
        check("space inside english id", matches("diamond ore", diamond), "spaces");
        check("polyphone chang", matches("chongqing", chongqing) && matches("zhongqing", chongqing), describe(chongqing));
        check("empty query accepts all", SearchQuery.parse("  ").isEmpty(), "empty");
        check("ranking prefers name", SearchQuery.parse("gold ore").score(gold) > SearchQuery.parse("gold ore").score(diamond), "rank");

        if (failures > 0) {
            System.out.println(failures + " check(s) failed");
            System.exit(1);
        }
        System.out.println("all search checks passed");
    }

    private static boolean matches(String query, SearchEntry entry) {
        return SearchQuery.parse(query).matches(entry);
    }

    private static boolean hasVariant(SearchEntry entry, String text) {
        for (String value : entry.pinyin()) {
            if (value.equals(text)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasInitial(SearchEntry entry, String text) {
        for (String value : entry.initials()) {
            if (value.equals(text)) {
                return true;
            }
        }
        return false;
    }

    private static String describe(SearchEntry entry) {
        return "pinyin=" + String.join("|", entry.pinyin()) + " initials=" + String.join("|", entry.initials());
    }

    private static void check(String name, boolean condition, String detail) {
        if (condition) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.out.println("FAIL " + name + " (" + detail + ")");
        }
    }
}
