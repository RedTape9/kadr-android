package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Rect;
import android.view.*;

import org.junit.*;
import org.robolectric.*;

import java.util.*;

/** Every look on every size of screen: text that can be read and nothing that is cut off. */
public class LooksTest extends Layouts {
    private static final Map<String, String> SIZES = new LinkedHashMap<>();

    static {
        SIZES.put("320", "w320dp-h568dp-port-mdpi");
        SIZES.put("600", "w600dp-h960dp-port-mdpi");
        SIZES.put("840", "w840dp-h700dp-land-mdpi");
    }

    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    @Rule public final org.junit.rules.TestName test = new org.junit.rules.TestName();
    private Showroom showroom;

    public LooksTest(String language) {
        super(language);
    }

    @Before
    public void fill() throws Exception {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .setInTouchMode(true);
        Showroom.quiet(app);
        if (!test.getMethodName().startsWith("nothing")) showroom = new Showroom(app);
    }

    @After
    public void close() {
        if (showroom != null) showroom.close();
    }

    /** Titles of videos may be longer than there is room, the words of the app may not. */
    @Override
    void assertTextFits(View view) {
        boolean title =
                view instanceof android.widget.TextView text
                        && Showroom.invented(text.getText().toString());
        if (!title) super.assertTextFits(view);
    }

    private void look(Appearance appearance, Accent accent) {
        app.settings.set(AppearancePreferences.APPEARANCE, appearance);
        app.settings.set(AppearancePreferences.ACCENT, accent);
    }

    private <T extends Activity> T show(Class<T> type, String size, String picture) throws Exception {
        T screen = Robolectric.buildActivity(type).setup().get();
        Showroom.settle();
        var config = screen.getResources().getConfiguration();
        for (int i = 0; i < 2; i++) {
            layout(screen, config.screenWidthDp, config.screenHeightDp, picture + "-" + size);
            Showroom.settle();
        }
        layout(screen, config.screenWidthDp, config.screenHeightDp, picture + "-" + size);
        return screen;
    }

    private void everything(String size, String picture) throws Exception {
        for (Class<? extends Activity> type :
                List.of(
                        LibraryActivity.class,
                        LiveActivity.class,
                        FilmsActivity.class,
                        NetworkActivity.class,
                        SettingsActivity.class))
            show(type, size, "look-" + picture + "-" + type.getSimpleName().replace("Activity", ""));
    }

    @Test
    public void everyLookIsReadable() throws Exception {
        Assume.assumeTrue(List.of("en", "de", "ru", "ar").contains(language));
        RuntimeEnvironment.setQualifiers("+" + SIZES.get("320"));
        Accent[] accents = Accent.values();
        for (Appearance appearance : List.of(Appearance.LIGHT, Appearance.DARK, Appearance.BLACK)) {
            look(appearance, accents[appearance.ordinal() % accents.length]);
            everything("320", appearance.name().toLowerCase(Locale.ROOT));
        }
    }

    @Test
    public void everySizeIsUsed() throws Exception {
        for (String size : List.of("320", "600", "840")) {
            RuntimeEnvironment.setQualifiers("+" + SIZES.get(size));
            everything(size, "size");
        }
    }

    @Test
    public void allAreasFitWithLettersTwiceAsLarge() throws Exception {
        large = true;
        RuntimeEnvironment.setQualifiers("+" + SIZES.get("320"));
        RuntimeEnvironment.setFontScale(2);
        for (Destination area : Destination.values()) {
            Screen screen = show(area.screen, "320", "large-area-" + area);
            View root = ((ViewGroup) screen.findViewById(android.R.id.content)).getChildAt(0);
            for (Destination each : Destination.values()) {
                View found = item(root, screen.getString(each.label));
                assertNotNull(each.name(), found);
                Rect place = new Rect(0, 0, found.getWidth(), found.getHeight());
                ((ViewGroup) root).offsetDescendantRectToMyCoords(found, place);
                assertTrue(each + " " + place, place.width() >= 48 && place.left >= 0);
                assertTrue(each + " " + place, place.right <= 320 && place.bottom <= 568);
            }
        }
    }

    private static View item(View view, String name) {
        if (view.getTooltipText() != null && name.contentEquals(view.getTooltipText()))
            return view;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = item(group.getChildAt(i), name);
                if (found != null) return found;
            }
        return null;
    }

    @Test
    public void nothingYetIsExplained() throws Exception {
        IptvFixture nothing = new IptvFixture(app, app.settings);
        app.iptv = nothing.iptv;
        app.plan();
        RuntimeEnvironment.setQualifiers("+" + SIZES.get("320"));
        everything("320", "empty");
        for (Class<? extends Activity> type :
                List.of(
                        HistoryActivity.class,
                        DownloadsActivity.class,
                        RecordingsActivity.class,
                        SourcesActivity.class,
                        GuideActivity.class))
            show(type, "320", "look-empty-" + type.getSimpleName().replace("Activity", ""));
        nothing.close();
    }

    @Test
    public void anotherLookIsAdoptedAtOnce() throws Exception {
        oneLanguageIsEnough();
        var settings = Robolectric.buildActivity(SettingsActivity.class).setup();
        int dark = settings.get().palette.background();
        look(Appearance.LIGHT, Accent.SKY);
        settings.get().adopt();
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertNotEquals(dark, settings.get().palette.background());
        RuntimeEnvironment.setQualifiers("+night");
        look(Appearance.SYSTEM, Accent.SKY);
        assertEquals(dark, show(HistoryActivity.class, "360", "look-night").palette.background());
        RuntimeEnvironment.setQualifiers("+notnight");
        assertNotEquals(dark, show(HistoryActivity.class, "360", "look-day").palette.background());
        PlayerActivity player =
                Robolectric.buildActivity(
                                PlayerActivity.class,
                                new android.content.Intent()
                                        .setData(android.net.Uri.parse("content://films/1")))
                        .setup()
                        .get();
        assertEquals("The player stays dark", dark, player.palette.background());
    }

    /** Unfolding builds the screen again; it has to be where it was. */
    @Test
    public void unfoldingKeepsThePlace() throws Exception {
        oneLanguageIsEnough();
        RuntimeEnvironment.setQualifiers("+w380dp-h800dp-port-mdpi");
        var library = Robolectric.buildActivity(LibraryActivity.class).setup();
        library.get().search();
        LibraryHeaderField.of(library.get()).setText("wind");
        var settings = Robolectric.buildActivity(SettingsActivity.class).setup();
        settings.get().enter(SettingsCatalog.root().children.get(2));
        var live = Robolectric.buildActivity(LiveActivity.class).setup();
        Showroom.settle();
        click(live.get(), R.string.search);
        ((android.widget.EditText) live.get().findViewById(R.id.live_search)).setText("nord");
        var films = Robolectric.buildActivity(FilmsActivity.class).setup();
        Showroom.settle();
        layout(films.get(), 380, 800, "fold-films");
        String shelf = films.get().getString(R.string.films_library);
        click(films.get(), shelf);

        RuntimeEnvironment.setQualifiers("+w760dp-h800dp-port-mdpi");
        for (var screen : List.of(library, settings, live, films)) screen.recreate();
        Showroom.settle();
        for (var screen : List.of(library, settings, live, films))
            layout(screen.get(), 760, 800, "unfolded-" + screen.get().getClass().getSimpleName());
        assertEquals("wind", LibraryHeaderField.of(library.get()).getText().toString());
        assertEquals(
                settings.get().getString(SettingsCatalog.root().children.get(2).title),
                settings.get().getTitle().toString());
        assertTrue(Views.shows(live.get().getWindow().getDecorView(), "Kanal Nord"));
        assertFalse(Views.shows(live.get().getWindow().getDecorView(), "Sportforum"));
        View root = films.get().getWindow().getDecorView();
        assertTrue("Still inside the shelf", Views.shows(root, shelf));
        assertFalse(Views.shows(root, films.get().getString(R.string.films_all)));
    }

    private void click(Activity screen, String label) {
        View root = screen.getWindow().getDecorView();
        ArrayList<View> views = new ArrayList<>();
        root.findViewsWithText(views, label, View.FIND_VIEWS_WITH_TEXT);
        views.get(0).performClick();
        Showroom.settle();
    }

    private static final class LibraryHeaderField {
        static android.widget.EditText of(Activity screen) {
            return screen.findViewById(R.id.library_search);
        }
    }
}
