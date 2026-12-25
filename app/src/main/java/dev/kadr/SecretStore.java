package dev.kadr;

/** Keeps passwords and private addresses, for example of IPTV providers or network shares. */
interface SecretStore {
    /**
     * @throws IllegalStateException if the value cannot be protected; it is not stored then
     */
    void put(String name, String value);

    /** Returns null if there is none or it cannot be read any more. Then ask the user again. */
    String get(String name);

    void remove(String name);

    /** Whether there is a value, even if it cannot be read any more. */
    default boolean contains(String name) {
        return get(name) != null;
    }
}
