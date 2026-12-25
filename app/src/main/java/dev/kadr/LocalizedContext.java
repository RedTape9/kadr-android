package dev.kadr;

import android.content.*;
import android.content.res.*;

import java.util.function.Supplier;

/**
 * Texts for the application and base of its services. Both outlive a change of language, so the resources are
 * looked up again on every use.
 */
final class LocalizedContext extends ContextWrapper {
    private final Supplier<Settings> settings;
    private Resources localized;

    LocalizedContext(Context base, Supplier<Settings> settings) {
        super(base);
        this.settings = settings;
    }

    public Resources getResources() {
        Configuration override = Language.override(getBaseContext(), settings.get());
        if (override == null) return super.getResources();
        if (localized == null
                || !localized.getConfiguration().getLocales().equals(override.getLocales()))
            localized = getBaseContext().createConfigurationContext(override).getResources();
        return localized;
    }

    public AssetManager getAssets() {
        return getResources().getAssets();
    }
}
