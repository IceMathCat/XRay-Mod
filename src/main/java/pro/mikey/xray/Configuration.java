package pro.mikey.xray;

import net.minecraftforge.common.ForgeConfigSpec;

public class Configuration
{
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final General general = new General();
    public static final Store store = new Store();
    public static final Suggest suggest = new Suggest();

    public static final ForgeConfigSpec.BooleanValue firstRun = BUILDER
            .comment("DO NOT TOUCH!", "This is not for you.", "This is used to check if it's the first time the mod has been run")
            .define("firstRun", true);

    public static class General {
        public final ForgeConfigSpec.BooleanValue showOverlay;
        public final ForgeConfigSpec.DoubleValue outlineThickness;

        General() {
            BUILDER.push("general");

            showOverlay = BUILDER
                    .comment("This allows you hide or show the overlay in the top right of the screen when XRay is enabled")
                    .define("showOverlay", true);

            outlineThickness = BUILDER
                    .comment("This allows you to set your own outline thickness, I find that 1.0 is perfect but others my",
                            "think differently. The max is 5.0")
                    .defineInRange("outlineThickness", 1.0, 1.0, 5.0);

            BUILDER.pop();
        }
    }

    public static class Store {
        public final ForgeConfigSpec.IntValue radius;
        public final ForgeConfigSpec.BooleanValue lavaActive;

        Store() {
            BUILDER.comment("DO NOT TOUCH!").push("store");

            radius = BUILDER
                    .comment("DO NOT TOUCH!", "This is not for you.")
                    .defineInRange("radius", 2, 0, 5);

            lavaActive = BUILDER
                    .comment("Memory value for if you're currently wanting Lava to be rendered into the mix")
                    .define("lavaActive", false);

            BUILDER.pop();
        }
    }


    public static class Suggest {
        public final ForgeConfigSpec.BooleanValue enabled;
        public final ForgeConfigSpec.IntValue rowsPerPage;
        public final ForgeConfigSpec.IntValue favorites;
        public final ForgeConfigSpec.IntValue recent;
        public final ForgeConfigSpec.IntValue frequent;
        public final ForgeConfigSpec.IntValue lastPicks;
        public final ForgeConfigSpec.IntValue recommend;
        public final ForgeConfigSpec.BooleanValue corrections;
        public final ForgeConfigSpec.BooleanValue inlineCompletion;
        public final ForgeConfigSpec.IntValue maxHistory;

        Suggest() {
            BUILDER.comment("Search suggestion panel: what you searched before, what you starred and what fits the current query").push("suggest");

            enabled = BUILDER
                    .comment("Show the suggestion panel when the search box is focused")
                    .define("enabled", true);

            rowsPerPage = BUILDER
                    .comment("Rows per page of the suggestion panel")
                    .defineInRange("rowsPerPage", 8, 4, 14);

            favorites = BUILDER
                    .comment("Starred words mixed into the first page")
                    .defineInRange("favorites", 2, 0, 8);

            recent = BUILDER
                    .comment("Recently searched words mixed into the first page")
                    .defineInRange("recent", 3, 0, 8);

            frequent = BUILDER
                    .comment("Most searched words mixed into the first page")
                    .defineInRange("frequent", 1, 0, 8);

            lastPicks = BUILDER
                    .comment("Blocks opened after a search, mixed into the first page")
                    .defineInRange("lastPicks", 1, 0, 8);

            recommend = BUILDER
                    .comment("Suggested words mixed into the first page")
                    .defineInRange("recommend", 1, 0, 8);

            corrections = BUILDER
                    .comment("Offer a did-you-mean row when a query matches almost nothing")
                    .define("corrections", true);

            inlineCompletion = BUILDER
                    .comment("Draw the remaining characters of the best candidate as gray text")
                    .define("inlineCompletion", true);

            maxHistory = BUILDER
                    .comment("How many searched words are remembered")
                    .defineInRange("maxHistory", 200, 20, 2000);

            BUILDER.pop();
        }
    }
    public static final ForgeConfigSpec SPEC = BUILDER.build();
}
