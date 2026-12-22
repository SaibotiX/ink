package ink.canvas;
import android.graphics.Canvas;

/** Something that can live on the page. To add one: write a class, give it a line in Things. */
interface Thing {
    /** a finished pen stroke */
    void pen(Stroke s);
    /** advance the world; called about 12 times a second, also while the pen is down */
    void step();
    /** paint the whole page; only called while the pen is up, because e-paper shows nothing else while it inks */
    void draw(Canvas c);
    /** milliseconds between ordinary frames; 0: the page stands still, is drawn only when dirty(), and the pen inks as on paper */
    int pace();
    /** true: draw now instead of waiting for pace() */
    boolean dirty();
    /** true once per big change: that frame gets a clean full refresh; clears dirty() */
    boolean fresh();
    /** the page was hidden and is back: do not count the time in between */
    void resumed();

    // ---- only for things that want them
    /** true: the page goes on moving while the pen is down. The fast pen layer would freeze it, so the ink is painted like everything else, a little later */
    default boolean live() { return false; }
    default void erase(Stroke path) {}
    default void undo() {}
    /** the pen writes only below this; above it, it taps like a finger. Asked after draw() of a thing that stands still */
    default float top() { return 0; }
    /** a finger tapped; true: it meant something here */
    default boolean tap(float x, float y) { return false; }
    /** 1: on, -1: back; false: the swipe leaves the thing */
    default boolean swipe(int d) { return false; }
    /** true: the page-turn buttons are this thing's, and come to key(1 or -1) */
    default boolean keys() { return false; }
    default void key(int d) {}
    /** true: there is something to hand over, and hand() gives it: "in" and "stroke" events */
    default boolean canHand() { return false; }
    default org.json.JSONArray hand() { return null; }
    /** the other side put something on the page; true: taken */
    default boolean said(org.json.JSONObject o) { return false; }
}
