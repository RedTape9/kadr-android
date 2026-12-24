package dev.kadr;

/** Carries the saved sound and picture over to an engine. */
public final class Tuning {
    private final Settings settings;
    private final MediaEngine engine;

    public Tuning(Settings settings, MediaEngine engine) {
        this.settings = settings;
        this.engine = engine;
    }

    /** Returns whether the media has to be loaded again before everything takes effect. */
    public boolean apply() {
        engine.volume(
                settings.get(SoundPreferences.BOOST)
                        ? settings.get(SoundPreferences.VOLUME)
                        : 100);
        Sound sound =
                new Sound(
                        settings.get(SoundPreferences.NIGHT),
                        settings.get(SoundPreferences.BALANCE));
        if (!sound.equals(engine.sound())) engine.sound(sound);
        Equalizer equalizer =
                settings.get(SoundPreferences.EQUALIZER_ON) ? lastEqualizer() : null;
        if (equalizer == null ? engine.equalizer() != null : !equalizer.equals(engine.equalizer()))
            engine.equalizer(equalizer);
        Look look =
                engine.look()
                        .withColours(
                                settings.get(PicturePreferences.BRIGHTNESS),
                                settings.get(PicturePreferences.CONTRAST),
                                settings.get(PicturePreferences.SATURATION),
                                settings.get(PicturePreferences.HUE));
        if (!look.equals(engine.look())) engine.look(look);
        engine.ratio(Ratio.parse(settings.get(PicturePreferences.RATIO)));
        Processing processing =
                new Processing(
                        settings.get(PicturePreferences.GAMMA),
                        settings.get(SoundPreferences.MONO),
                        settings.get(SoundPreferences.PASSTHROUGH));
        if (processing.equals(engine.processing())) return false;
        engine.processing(processing);
        return true;
    }

    /**
     * @param value null turns the equalizer off but keeps the last one
     */
    public void equalizer(Equalizer value) {
        if (value != null) settings.set(SoundPreferences.EQUALIZER, value.text());
        settings.set(SoundPreferences.EQUALIZER_ON, value != null);
        apply();
    }

    /** The equalizer that is on or was on last; flat if there never was one. */
    public Equalizer lastEqualizer() {
        Equalizer last = Equalizer.parse(settings.get(SoundPreferences.EQUALIZER));
        return last == null ? Equalizer.flat() : last;
    }
}
