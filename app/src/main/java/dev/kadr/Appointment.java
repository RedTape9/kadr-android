package dev.kadr;

/**
 * Something the app has to do at a certain time for a programme.
 *
 * @param id 0 for a new one
 * @param key of the channel, stable across updates of the source
 * @param channel its name
 * @param due when to act, in milliseconds since 1970
 * @param options of the purpose, or empty
 */
record Appointment(
        long id,
        Purpose purpose,
        long source,
        String key,
        String channel,
        String title,
        long start,
        long stop,
        long due,
        String options) {
    /** Names are stored. */
    enum Purpose {
        REMINDER,
        /** Options are {@link RecordingPlan}. */
        RECORDING
    }

    static Appointment of(Purpose purpose, Broadcast broadcast, long due, String options) {
        return new Appointment(
                0,
                purpose,
                broadcast.channel().source(),
                broadcast.channel().key(),
                broadcast.channel().name(),
                broadcast.programme().title(),
                broadcast.programme().start(),
                broadcast.programme().stop(),
                due,
                options);
    }

    /** The same as {@link Broadcast#name}. */
    String name() {
        return Broadcast.name(source, key, start);
    }
}
