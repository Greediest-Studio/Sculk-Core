package sculk.core.compatmap;

/** Registry paths are not display names. Already formatted/localized names stay intact. */
public final class BiomeNames {
    private BiomeNames() { }
    public static String readable(String name) {
        if (name == null || name.isEmpty()) return "Unknown";
        if (!name.matches("[a-z0-9_]+")) return name;
        StringBuilder result = new StringBuilder();
        for (String word : name.split("_+")) {
            if (word.isEmpty()) continue;
            if (result.length() > 0) result.append(' ');
            result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return result.toString();
    }
}
