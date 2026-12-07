package fr.enimaloc.catapult.service.gsi;

/** The configuration file a game reads to send its state to Catapult (Valve's KeyValues text format). */
public final class GsiConfigFile {

    /** The name a download is saved under: the game finds the file by its {@code gamestate_integration_} prefix. */
    public static final String FILE_NAME = "gamestate_integration_catapult.cfg";

    private static final String CS2_DATA = "provider tournamentdraft map map_round_wins round player_id player_state "
            + "player_weapons player_match_stats player_position phase_countdowns allplayers_id allplayers_state "
            + "allplayers_match_stats allplayers_weapons allplayers_position allgrenades bomb";
    private static final String DOTA2_DATA = "provider map player hero abilities items events buildings league "
            + "draft wearables minimap roshan couriers neutralitems";

    private GsiConfigFile() {
    }

    /**
     * The file of {@code game}, posting to {@code publicBaseUrl}/api/gsi with {@code token}.
     *
     * @throws IllegalStateException when {@code publicBaseUrl} is blank (app.base-url is not set)
     */
    public static String render(GsiGame game, String token, String publicBaseUrl) {
        if (publicBaseUrl == null || publicBaseUrl.isBlank()) {
            throw new IllegalStateException("app.base-url is not set: the game state integration file has no "
                    + "address to send to");
        }
        String base = publicBaseUrl.strip();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        StringBuilder out = new StringBuilder();
        out.append("\"Catapult Game State Integration\"\n{\n");
        out.append("    \"uri\" \"").append(base).append("/api/gsi\"\n");
        out.append("    \"timeout\" \"5.0\"\n    \"buffer\" \"0.1\"\n    \"throttle\" \"0.5\"\n");
        out.append("    \"heartbeat\" \"30.0\"\n");
        out.append("    \"auth\"\n    {\n        \"token\" \"").append(token).append("\"\n    }\n");
        out.append("    \"data\"\n    {\n");
        for (String section : (game == GsiGame.CS2 ? CS2_DATA : DOTA2_DATA).split(" ")) {
            out.append("        \"").append(section).append("\" \"1\"\n");
        }
        out.append("    }\n}\n");
        return out.toString();
    }
}
