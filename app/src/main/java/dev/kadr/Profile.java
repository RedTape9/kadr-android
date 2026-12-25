package dev.kadr;

/**
 * Somebody who watches TV here.
 *
 * @param name empty for the first one until it is renamed
 * @param age up to which programmes are allowed, or 0 for all
 * @param words lock everything with them in its name, separated by commas
 * @param listed whether locked entries stay in the lists, with a lock
 * @param settings whether settings and sources are locked, too
 * @param locks number of entries the user has locked
 */
record Profile(
        long id,
        String name,
        boolean active,
        int age,
        String words,
        boolean listed,
        boolean settings,
        int locks) {
    static final int LONGEST_WORDS = 500;

    /** Whether leaving it needs the PIN. */
    boolean restricted() {
        return age > 0 || !words.isEmpty() || settings || locks > 0;
    }

    String title(android.content.Context context) {
        return name.isEmpty() ? context.getString(R.string.profile_first) : name;
    }

    Profile with(int age, String words, boolean listed, boolean settings) {
        return new Profile(id, name, active, age, words, listed, settings, locks);
    }
}
