/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.navigation;

import android.app.Activity;
import android.app.Application;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;

/**
 * Gives Instagram's bottom tab bar a frosted glass look.
 * <p>
 * The bar is located by its resource id, so no Instagram bytecode is touched. Its background is
 * replaced by a {@link GlassDrawable}. On Android 12+ the drawable shows a live, blurred copy of
 * whatever is drawn behind the bar, recorded every frame into a {@link RenderNode} that reuses the
 * existing display lists of the views behind it. Video surfaces are not part of the window's
 * drawing, so their frames are copied with {@link PixelCopy} instead. Older versions get a
 * translucent frosted tint.
 * <p>
 * Instagram 456 styles the bar in {@code MainTabUtil.applyTabBarStyle} as FIXED, FLOATING or
 * FIXED_IN_FLOATING_POSITION. Only FLOATING drops the bottom margin of the content containers, so
 * only there content scrolls behind the bar. The bar view then stays full width and its pill is
 * drawn by an {@link InsetDrawable}; the glass keeps those insets and is lifted off the bottom edge.
 * FIXED keeps a solid bar background, which becomes a frosted tint.
 */
@SuppressWarnings("unused")
public final class GlassNavigationBar {
    private static final String MAIN_ACTIVITY = "com.instagram.mainactivity.InstagramMainActivity";

    /** Container ids of the bottom tab bar, most specific first. */
    private static final String[] BAR_IDS = {"tab_bar", "floating_tab_bar", "bottom_tab_bar"};
    /** Individual tab ids, used to find the container if none of {@link #BAR_IDS} resolves. */
    private static final String[] TAB_IDS = {"feed_tab", "profile_tab", "clips_tab", "search_tab"};
    /**
     * Views drawn over the bar: its divider, and the scrim Instagram adds above the floating bar,
     * which would darken the lower half of the glass.
     */
    private static final String[] HIDDEN_IDS = {"tab_bar_shadow", "tab_bar_divider", "floating_tab_bar_nav_bar_gradient"};
    /** View tag holding the bar's style enum (FIXED, FLOATING, FIXED_IN_FLOATING_POSITION). */
    private static final String STYLE_TAG_ID = "tab_bar_style";

    private static final float SATURATION = 1.7f;
    private static final float SHADOW_RADIUS_DP = 10f;
    private static final float SHADOW_OFFSET_DP = 3f;
    private static final float EDGE_WIDTH_DP = 1f;
    /** Instagram's dark surface, used when the dark tone is forced over a light theme. */
    private static final int DARK_SURFACE = 0xFF0C1014;
    /** A solid child at least this share of the bar's width is treated as a background fill. */
    private static final float FILL_WIDTH_RATIO = 0.94f;
    /** Frames between checks for decoration views Instagram adds or shows again. */
    private static final int DECORATION_CHECK_FRAMES = 30;
    /** Time between copies of a video frame for the glass, about 15 frames a second. */
    private static final long SURFACE_COPY_INTERVAL_MS = 66;

    // Entries are removed when the activity is destroyed.
    private static final Map<Activity, Controller> controllers = new HashMap<>();
    private static boolean registered;

    private GlassNavigationBar() {
    }

    /**
     * Called once from settings initialization when the patch is included.
     */
    public static void register() {
        if (registered) return;
        registered = true;
        try {
            if (!Pref.glassNavigationBar()) return;
            Application app = (Application) Utils.getContext().getApplicationContext();
            app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override
                public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
                    if (!MAIN_ACTIVITY.equals(activity.getClass().getName())) return;
                    try {
                        Controller controller = new Controller(activity);
                        controllers.put(activity, controller);
                        controller.start();
                    } catch (Throwable t) {
                        Logger.printException(() -> "Glass navigation bar: attach failed", t);
                    }
                }

                @Override
                public void onActivityResumed(@NonNull Activity activity) {
                    Controller controller = controllers.get(activity);
                    // The style may have changed in Piko settings.
                    if (controller != null) controller.reloadStyle();
                }

                @Override
                public void onActivityDestroyed(@NonNull Activity activity) {
                    Controller controller = controllers.remove(activity);
                    if (controller != null) controller.stop();
                }

                @Override public void onActivityStarted(@NonNull Activity activity) {}
                @Override public void onActivityPaused(@NonNull Activity activity) {}
                @Override public void onActivityStopped(@NonNull Activity activity) {}
                @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {}
            });
        } catch (Throwable t) {
            Logger.printException(() -> "Glass navigation bar: register failed", t);
        }
    }

    private static int id(String name) {
        return ResourceUtils.getIdentifier(ResourceType.ID, name);
    }

    private static boolean isDark(int color) {
        return (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) < 128;
    }

    /**
     * The user's choices for the glass, from Piko settings.
     */
    static final class Style {
        final int blurDp;
        /** Tint opacity in percent. */
        final int opacity;
        final String tone;
        final int gapDp;
        final boolean edge;
        final boolean bubble;

        Style(int blurDp, int opacity, String tone, int gapDp, boolean edge, boolean bubble) {
            this.blurDp = blurDp;
            this.opacity = opacity;
            this.tone = tone == null ? "auto" : tone;
            this.gapDp = gapDp;
            this.edge = edge;
            this.bubble = bubble;
        }

        static Style load() {
            return new Style(Pref.glassNavigationBarBlur(), Pref.glassNavigationBarOpacity(),
                    Pref.glassNavigationBarTone(), Pref.glassNavigationBarGap(),
                    Pref.glassNavigationBarEdge(), Pref.glassNavigationBarBubble());
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Style)) return false;
            Style style = (Style) other;
            return blurDp == style.blurDp && opacity == style.opacity && tone.equals(style.tone)
                    && gapDp == style.gapDp && edge == style.edge && bubble == style.bubble;
        }

        @Override
        public int hashCode() {
            return ((blurDp * 31 + opacity) * 31 + gapDp) * 31 + tone.hashCode();
        }
    }

    /**
     * Colors of the glass for a style and Instagram's bar color.
     */
    static final class Palette {
        /** Instagram's opaque bar color the palette was made for. */
        final int instagramColor;
        final Style style;
        final boolean dark;
        /** Over the blurred backdrop. */
        final int tint;
        /** Without blur the backdrop is noisy, so the tint stays nearly opaque. */
        final int tintNoBlur;
        /** Top highlight, fading out towards the middle. */
        final int sheen;
        /** Edge stroke, from the top to the bottom. */
        final int edgeTop;
        final int edgeBottom;
        /** Stands in for a video surface until its first frame is copied. */
        final int surfaceFill;
        /** Selected tab bubble. */
        final int bubbleFill;
        final int bubbleStroke;
        final int shadow;
        /** Applied to the blurred backdrop: more vivid, and slightly toned towards the glass. */
        final ColorMatrix backdrop = new ColorMatrix();

        Palette(int instagramColor, Style style) {
            this.instagramColor = instagramColor;
            this.style = style;
            int base;
            if ("light".equals(style.tone)) {
                base = isDark(instagramColor) ? Color.WHITE : instagramColor;
            } else if ("dark".equals(style.tone)) {
                base = isDark(instagramColor) ? instagramColor : DARK_SURFACE;
            } else {
                base = instagramColor;
            }
            dark = isDark(base);
            int rgb = base & 0x00FFFFFF;
            int alpha = Math.round(style.opacity * 2.55f);
            tint = rgb | (alpha << 24);
            tintNoBlur = rgb | (Math.max(alpha, 0xE6) << 24);
            float scale;
            float offset;
            if (dark) {
                sheen = 0x1AFFFFFF;
                edgeTop = 0x59FFFFFF;
                edgeBottom = 0x12FFFFFF;
                surfaceFill = 0xFF3A3A3E;
                bubbleFill = 0x2EFFFFFF;
                bubbleStroke = 0x29FFFFFF;
                shadow = 0x40000000;
                scale = 0.9f;
                offset = 0f;
            } else {
                sheen = 0x66FFFFFF;
                edgeTop = 0xD9FFFFFF;
                edgeBottom = 0x1A000000;
                surfaceFill = 0xFFD6D6DA;
                bubbleFill = 0x1A000000;
                bubbleStroke = 0x12000000;
                shadow = 0x29000000;
                scale = 0.9f;
                offset = 0.1f * 255f;
            }
            backdrop.setSaturation(SATURATION);
            backdrop.postConcat(new ColorMatrix(new float[]{
                    scale, 0, 0, 0, offset,
                    0, scale, 0, 0, offset,
                    0, 0, scale, 0, offset,
                    0, 0, 0, 1, 0,
            }));
        }
    }

    /**
     * A video surface under the glass, in decor coordinates.
     */
    static final class SurfacePatch {
        /** Whole surface view. */
        final RectF bounds = new RectF();
        /** Part shown on screen: clipped by its parents and the glass. */
        final RectF visible = new RectF();
        /** Last copied frame of the whole surface, or null. */
        @Nullable
        Bitmap frame;
    }

    /**
     * Copies of a video surface's frames, double buffered.
     */
    private static final class SurfaceFrames {
        @Nullable
        Bitmap front;
        @Nullable
        Bitmap back;
        boolean pending;
        long requestedAt;
    }

    /**
     * Tracks the tab bar of one main activity and refreshes the glass backdrop before every frame.
     */
    private static final class Controller implements ViewTreeObserver.OnPreDrawListener {
        private final View decor;
        private final float density;
        private final int[] barIds;
        private final int[] tabIds;
        private final int[] hiddenIds;
        private final int styleTagId;
        private final int[] decorLocation = new int[2];
        private final int[] barLocation = new int[2];
        private final List<SurfacePatch> surfaces = new ArrayList<>();
        private final RectF capture = new RectF();
        /** Selected-tab backgrounds already restyled, with the tone they were restyled for. */
        private final Map<Drawable, Boolean> bubbles = new WeakHashMap<>();
        private final Map<SurfaceView, SurfaceFrames> surfaceFrames = new WeakHashMap<>();
        private final Handler handler = new Handler(Looper.getMainLooper());

        private Style style;
        private View bar;
        private GlassDrawable glass;
        private int gap;
        /** Gap added to Instagram's own height and bottom padding of the bar. */
        private int heightGap;
        private int paddingGap;
        private int liftedHeight = -1;
        private int liftedPadding = -1;
        private int frames;
        private boolean redrawScheduled;
        private boolean failed;

        Controller(Activity activity) {
            this.decor = activity.getWindow().getDecorView();
            this.density = decor.getResources().getDisplayMetrics().density;
            this.barIds = ids(BAR_IDS);
            this.tabIds = ids(TAB_IDS);
            this.hiddenIds = ids(HIDDEN_IDS);
            this.styleTagId = id(STYLE_TAG_ID);
            setStyle(Style.load());
        }

        private static int[] ids(String[] names) {
            int[] result = new int[names.length];
            for (int i = 0; i < names.length; i++) result[i] = id(names[i]);
            return result;
        }

        private void setStyle(Style value) {
            style = value;
            gap = Math.round(value.gapDp * density);
            if (glass != null) {
                glass.setPalette(new Palette(glass.palette.instagramColor, value));
                if (!glass.floating) glass.setLift(0);
            }
        }

        void reloadStyle() {
            try {
                Style value = Style.load();
                if (value.equals(style)) return;
                setStyle(value);
                if (bar != null) bar.invalidate();
            } catch (Throwable t) {
                Logger.printException(() -> "Glass navigation bar: style reload failed", t);
            }
        }

        void start() {
            decor.getViewTreeObserver().addOnPreDrawListener(this);
        }

        void stop() {
            ViewTreeObserver observer = decor.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnPreDrawListener(this);
            handler.removeCallbacksAndMessages(null);
            bar = null;
            glass = null;
        }

        @Override
        public boolean onPreDraw() {
            if (failed) return true;
            try {
                View current = bar;
                if (current == null || !current.isAttachedToWindow()) {
                    current = findBar();
                    if (current == null) return true;
                    bind(current);
                }
                if (current.getVisibility() != View.VISIBLE || current.getWidth() == 0) return true;

                // Instagram restyles the bar on theme, session and layout changes.
                if (current.getBackground() != glass) adopt(current);
                if (glass.floating) lift(current);
                else unlift(current);
                if (style.bubble) styleBubbles(current);
                if (frames++ % DECORATION_CHECK_FRAMES == 0) hideDecorations();

                decor.getLocationInWindow(decorLocation);
                current.getLocationInWindow(barLocation);
                int x = barLocation[0] - decorLocation[0];
                int y = barLocation[1] - decorLocation[1];
                Rect shape = glass.shape;
                capture.set(x + shape.left, y + shape.top, x + shape.right, y + shape.bottom);
                surfaces.clear();
                if (glass.blurs()) {
                    collectSurfaces(decor, 0f, 0f, -Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, current);
                }
                glass.record(decor, current, x, y, surfaces);
            } catch (Throwable t) {
                // Never break drawing of the whole window: fall back to Instagram's own bar.
                failed = true;
                Logger.printException(() -> "Glass navigation bar: disabled after error", t);
            }
            return true;
        }

        @Nullable
        private View findBar() {
            for (int id : barIds) {
                if (id == 0) continue;
                View view = decor.findViewById(id);
                if (view != null) return view;
            }
            for (int id : tabIds) {
                if (id == 0) continue;
                View tab = decor.findViewById(id);
                if (tab != null && tab.getParent() instanceof View) return (View) tab.getParent();
            }
            return null;
        }

        private void bind(View view) {
            bar = view;
            glass = new GlassDrawable(density, new Palette(Color.WHITE, style));
            heightGap = 0;
            paddingGap = 0;
            liftedHeight = -1;
            liftedPadding = -1;
            adopt(view);
            Logger.printDebug(() -> "Glass navigation bar: bound to " + view.getClass().getName());
        }

        /**
         * Puts the glass drawable behind the bar, keeping Instagram's surface color for its tone.
         */
        private void adopt(View view) {
            Drawable original = view.getBackground();
            boolean floating = original instanceof InsetDrawable || isFloatingStyle(view);
            Rect insets = new Rect();
            int pillHeight = 0;
            // The insets place the pill inside the full-width bar. The glass has no padding, so
            // setBackground keeps the padding Instagram set for the tabs.
            if (original instanceof InsetDrawable) {
                original.getPadding(insets);
                ViewGroup.LayoutParams params = view.getLayoutParams();
                if (params != null && params.height > 0) {
                    int height = params.height == liftedHeight ? params.height - heightGap : params.height;
                    pillHeight = height - insets.top - insets.bottom;
                }
            } else if (floating && original instanceof GlassDrawable) {
                GlassDrawable previous = (GlassDrawable) original;
                insets.set(previous.baseInsets);
                pillHeight = previous.pillHeight;
            }
            glass.setShape(floating, insets, pillHeight);
            glass.setPalette(new Palette(surfaceColor(original), style));
            view.setBackground(glass);

            // Opaque solid fills inside the bar would hide the glass.
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    Drawable background = child.getBackground();
                    if (background instanceof ColorDrawable && Color.alpha(((ColorDrawable) background).getColor()) == 0xFF
                            && child.getWidth() >= view.getWidth() * FILL_WIDTH_RATIO) {
                        child.setBackground(null);
                    }
                }
            }
            hideDecorations();
        }

        /**
         * Floats the pill above the bottom edge. Instagram sizes the floating bar to end at the
         * navigation inset, so the bar grows by the gap and its tabs, aligned to its bottom
         * padding, move up with the glass. Instagram sets the height and the padding on different
         * occasions, so the gap is tracked for each: whichever Instagram sets again gets the gap
         * again, and only once.
         */
        private void lift(View view) {
            ViewGroup.LayoutParams params = view.getLayoutParams();
            if (params == null || params.height <= 0) return;
            if (params.height != liftedHeight) heightGap = 0;
            if (heightGap != gap) {
                params.height += gap - heightGap;
                heightGap = gap;
                view.setLayoutParams(params);
            }
            liftedHeight = params.height;

            int padding = view.getPaddingBottom();
            if (padding != liftedPadding) paddingGap = 0;
            if (paddingGap != gap) {
                padding += gap - paddingGap;
                paddingGap = gap;
                view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(), padding);
            }
            liftedPadding = padding;
            glass.setLift(gap);
        }

        /**
         * Takes the gap back when Instagram switches to a fixed bar without sizing it again.
         */
        private void unlift(View view) {
            ViewGroup.LayoutParams params = view.getLayoutParams();
            if (params != null && heightGap != 0 && params.height == liftedHeight) {
                params.height -= heightGap;
                view.setLayoutParams(params);
            }
            int padding = view.getPaddingBottom();
            if (paddingGap != 0 && padding == liftedPadding) {
                view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(), padding - paddingGap);
            }
            heightGap = 0;
            paddingGap = 0;
            liftedHeight = -1;
            liftedPadding = -1;
        }

        private void hideDecorations() {
            for (int id : hiddenIds) {
                if (id == 0) continue;
                View view = decor.findViewById(id);
                if (view != null && view.getAlpha() != 0f) view.setAlpha(0f);
            }
        }

        /**
         * Instagram's selected tab sits on a solid rounded rectangle: a state list whose selected
         * state is a layer holding a {@link GradientDrawable}. It becomes a translucent bubble.
         */
        private void styleBubbles(View view) {
            if (!(view instanceof ViewGroup)) return;
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                styleBubble(child);
                if (child instanceof ViewGroup) {
                    ViewGroup tab = (ViewGroup) child;
                    for (int j = 0; j < tab.getChildCount(); j++) styleBubble(tab.getChildAt(j));
                }
            }
        }

        private void styleBubble(View view) {
            Drawable background = view.getBackground();
            if (!(background instanceof StateListDrawable)) return;
            Palette palette = glass.palette;
            Boolean styledDark = bubbles.get(background);
            if (styledDark != null && styledDark == palette.dark) return;

            StateListDrawable states = (StateListDrawable) background;
            boolean styled = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                for (int i = 0; i < states.getStateCount(); i++) {
                    styled |= styleBubbleShape(states.getStateDrawable(i), palette);
                }
            } else if (view.isSelected()) {
                styled = styleBubbleShape(states.getCurrent(), palette);
            }
            if (styled) {
                bubbles.put(background, palette.dark);
                background.invalidateSelf();
            }
        }

        private boolean styleBubbleShape(@Nullable Drawable drawable, Palette palette) {
            if (drawable instanceof LayerDrawable) {
                LayerDrawable layers = (LayerDrawable) drawable;
                boolean styled = false;
                for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                    styled |= styleBubbleShape(layers.getDrawable(i), palette);
                }
                return styled;
            }
            if (drawable instanceof GradientDrawable) {
                GradientDrawable shape = (GradientDrawable) drawable.mutate();
                shape.setColor(palette.bubbleFill);
                shape.setStroke(Math.max(1, Math.round(EDGE_WIDTH_DP * density)), palette.bubbleStroke);
                return true;
            }
            return false;
        }

        /**
         * Collects, in decor coordinates, the video surfaces under the glass. A surface view shows
         * through a hole in the window, which the backdrop cannot record: its last copied frame is
         * drawn there instead. The clip is the area the surface's parents let it show in.
         */
        private void collectSurfaces(View view, float left, float top,
                                     float clipLeft, float clipTop, float clipRight, float clipBottom, View skip) {
            if (view == skip || view.getVisibility() != View.VISIBLE) return;
            float right = left + view.getWidth();
            float bottom = top + view.getHeight();
            float visibleLeft = Math.max(Math.max(left, clipLeft), capture.left);
            float visibleTop = Math.max(Math.max(top, clipTop), capture.top);
            float visibleRight = Math.min(Math.min(right, clipRight), capture.right);
            float visibleBottom = Math.min(Math.min(bottom, clipBottom), capture.bottom);
            if (visibleLeft >= visibleRight || visibleTop >= visibleBottom) return;

            if (view instanceof SurfaceView) {
                SurfacePatch patch = new SurfacePatch();
                patch.bounds.set(left, top, right, bottom);
                patch.visible.set(visibleLeft, visibleTop, visibleRight, visibleBottom);
                patch.frame = copyFrame((SurfaceView) view);
                surfaces.add(patch);
                return;
            }
            if (!(view instanceof ViewGroup)) return;
            ViewGroup group = (ViewGroup) view;
            if (group.getClipChildren()) {
                clipLeft = Math.max(clipLeft, left);
                clipTop = Math.max(clipTop, top);
                clipRight = Math.min(clipRight, right);
                clipBottom = Math.min(clipBottom, bottom);
            }
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                collectSurfaces(child,
                        left + child.getLeft() - group.getScrollX() + child.getTranslationX(),
                        top + child.getTop() - group.getScrollY() + child.getTranslationY(),
                        clipLeft, clipTop, clipRight, clipBottom, skip);
            }
        }

        /**
         * Latest copied frame of a video surface, scaled down since it is blurred anyway, and
         * requests the next one. While a video plays under the glass, each finished copy redraws
         * the bar, which keeps the copies coming without the rest of the screen changing.
         */
        @Nullable
        private Bitmap copyFrame(SurfaceView view) {
            SurfaceFrames copies = surfaceFrames.get(view);
            if (copies == null) {
                copies = new SurfaceFrames();
                surfaceFrames.put(view, copies);
            }
            if (copies.pending) return copies.front;

            long wait = copies.requestedAt + SURFACE_COPY_INTERVAL_MS - SystemClock.uptimeMillis();
            if (wait > 0) {
                scheduleRedraw(wait);
                return copies.front;
            }
            Surface surface = view.getHolder().getSurface();
            if (surface == null || !surface.isValid() || view.getWidth() <= 0 || view.getHeight() <= 0) {
                return copies.front;
            }

            // Coarser copies for stronger blur: their pixels disappear in it.
            int scale = Math.max(2, Math.min(8, Math.round(style.blurDp * density / 6f)));
            int width = Math.max(1, view.getWidth() / scale);
            int height = Math.max(1, view.getHeight() / scale);
            Bitmap target = copies.back;
            if (target == null || target.getWidth() != width || target.getHeight() != height) {
                target = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            }
            SurfaceFrames requested = copies;
            Bitmap destination = target;
            requested.pending = true;
            requested.requestedAt = SystemClock.uptimeMillis();
            try {
                PixelCopy.request(view, destination, result -> {
                    requested.pending = false;
                    if (result == PixelCopy.SUCCESS) {
                        // A Java write marks the pixels as changed, so the renderer uploads the
                        // new frame instead of reusing its cached copy of this bitmap.
                        destination.setPixel(0, 0, destination.getPixel(0, 0));
                        requested.back = requested.front;
                        requested.front = destination;
                    } else {
                        requested.back = destination;
                    }
                    View current = bar;
                    if (current != null) current.invalidate();
                }, handler);
            } catch (RuntimeException e) {
                // The surface went away between the check and the request.
                requested.pending = false;
            }
            return copies.front;
        }

        private void scheduleRedraw(long delay) {
            if (redrawScheduled) return;
            redrawScheduled = true;
            handler.postDelayed(() -> {
                redrawScheduled = false;
                View current = bar;
                if (current != null) current.invalidate();
            }, delay);
        }

        private boolean isFloatingStyle(View view) {
            if (styleTagId == 0) return false;
            Object style = view.getTag(styleTagId);
            return style instanceof Enum<?> && "FLOATING".equals(((Enum<?>) style).name());
        }

        private int surfaceColor(@Nullable Drawable background) {
            if (background instanceof InsetDrawable) {
                Integer pill = opaquePaintColor(((DrawableWrapper) background).getDrawable());
                if (pill != null) return pill;
            }
            if (background instanceof ColorDrawable) {
                int color = ((ColorDrawable) background).getColor();
                if (Color.alpha(color) > 0) return color | 0xFF000000;
            }
            if (background instanceof GlassDrawable) return ((GlassDrawable) background).palette.instagramColor;
            int night = decor.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return night == Configuration.UI_MODE_NIGHT_YES ? Color.BLACK : Color.WHITE;
        }

        /**
         * Fill color of Instagram's obfuscated pill drawable. Its shadow paint is also opaque and
         * shader-less between draws, but keeps the default black, so another opaque color wins.
         */
        @Nullable
        private static Integer opaquePaintColor(@Nullable Drawable drawable) {
            if (drawable == null) return null;
            Integer found = null;
            try {
                for (Field field : drawable.getClass().getDeclaredFields()) {
                    if (field.getType() != Paint.class) continue;
                    field.setAccessible(true);
                    Paint paint = (Paint) field.get(drawable);
                    if (paint == null || paint.getShader() != null || Color.alpha(paint.getColor()) != 0xFF) continue;
                    if (paint.getColor() != Color.BLACK) return paint.getColor();
                    found = paint.getColor();
                }
            } catch (Throwable ignored) {
                // Fall back to the theme color.
            }
            return found;
        }
    }

    /**
     * Glass surface: soft shadow, blurred backdrop, tone tint, top sheen and a light edge.
     */
    static final class GlassDrawable extends Drawable {
        private final float density;
        private final boolean blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
        private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint surfacePaint = new Paint();
        private final Paint framePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        /** Glass shape inside the bounds; the pill in floating style. */
        final Rect shape = new Rect();
        private final RectF rect = new RectF();
        private final RectF edge = new RectF();
        private final Path clip = new Path();
        /** Instagram's pill insets, without the lift. */
        final Rect baseInsets = new Rect();
        /** Height of Instagram's pill, or 0 if unknown. Kept when the bar's height changes. */
        int pillHeight;
        @Nullable
        private final Object backdrop; // RenderNode on Android 12+

        Palette palette;
        boolean floating;
        private int lift;

        GlassDrawable(float density, Palette palette) {
            this.density = density;
            edgePaint.setStyle(Paint.Style.STROKE);
            edgePaint.setStrokeWidth(Math.max(1f, EDGE_WIDTH_DP * density));
            shadowPaint.setColor(Color.TRANSPARENT);
            backdrop = blurSupported ? Backdrop.create() : null;
            setPalette(palette);
        }

        /** Whether the backdrop is recorded and blurred. */
        boolean blurs() {
            return backdrop != null && palette.style.blurDp > 0;
        }

        void setPalette(Palette value) {
            palette = value;
            tintPaint.setColor(blurSupported ? value.tint : value.tintNoBlur);
            surfacePaint.setColor(value.surfaceFill);
            shadowPaint.setShadowLayer(SHADOW_RADIUS_DP * density, 0f, SHADOW_OFFSET_DP * density, value.shadow);
            if (backdrop != null) Backdrop.setEffect(backdrop, value.style.blurDp * density, value.backdrop);
            updateShape(getBounds());
            invalidateSelf();
        }

        void setShape(boolean floating, Rect insets, int pillHeight) {
            this.floating = floating;
            baseInsets.set(floating ? insets : new Rect());
            this.pillHeight = floating ? pillHeight : 0;
            if (!floating) lift = 0;
            updateShape(getBounds());
            invalidateSelf();
        }

        void setLift(int value) {
            if (lift == value) return;
            lift = value;
            updateShape(getBounds());
            invalidateSelf();
        }

        void record(View root, View bar, int x, int y, List<SurfacePatch> surfaces) {
            if (blurs() && !shape.isEmpty()) {
                Backdrop.record(backdrop, root, bar, x + shape.left, y + shape.top,
                        shape.width(), shape.height(), palette.surfaceFill, surfaces, surfacePaint, framePaint);
            }
        }

        private float radius() {
            return floating ? shape.height() / 2f : 0f;
        }

        private void updateShape(Rect bounds) {
            int bottom = bounds.bottom - baseInsets.bottom - lift;
            int top = pillHeight > 0 ? Math.max(bounds.top, bottom - pillHeight) : bounds.top + baseInsets.top;
            shape.set(bounds.left + baseInsets.left, top, bounds.right - baseInsets.right, bottom);
            if (shape.isEmpty()) shape.set(bounds);
            rect.set(shape);
            float half = edgePaint.getStrokeWidth() / 2f;
            edge.set(rect.left + half, rect.top + half, rect.right - half, rect.bottom - half);
            clip.reset();
            float r = radius();
            clip.addRoundRect(rect, r, r, Path.Direction.CW);

            if (shape.isEmpty()) return;
            edgePaint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                    palette.edgeTop, palette.edgeBottom, Shader.TileMode.CLAMP));
            sheenPaint.setShader(new LinearGradient(0, rect.top, 0, rect.centerY(),
                    palette.sheen, palette.sheen & 0x00FFFFFF, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            updateShape(bounds);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (getBounds().isEmpty() || shape.isEmpty()) return;
            float radius = radius();
            boolean edgeLight = palette.style.edge;

            int save;
            if (floating) {
                // Soft shadow outside the pill only, so it does not darken the glass.
                save = canvas.save();
                canvas.clipOutPath(clip);
                canvas.drawRoundRect(rect, radius, radius, shadowPaint);
                canvas.restoreToCount(save);
            }

            save = canvas.save();
            canvas.clipPath(clip);
            if (blurs() && canvas.isHardwareAccelerated()) {
                Backdrop.draw(canvas, backdrop, shape);
            }
            canvas.drawRect(rect, tintPaint);
            if (edgeLight) canvas.drawRect(rect.left, rect.top, rect.right, rect.centerY(), sheenPaint);
            canvas.restoreToCount(save);

            if (!edgeLight) return;
            if (floating) {
                float r = radius - edgePaint.getStrokeWidth() / 2f;
                canvas.drawRoundRect(edge, r, r, edgePaint);
            } else {
                canvas.drawLine(edge.left, edge.top, edge.right, edge.top, edgePaint);
            }
        }

        @Override
        public void getOutline(@NonNull Outline outline) {
            outline.setRoundRect(shape, radius());
            // A translucent surface lets an elevation shadow show through: the shadow is drawn above.
            outline.setAlpha(0f);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Android 12+ backdrop: a render node holding a blurred recording of the views behind the bar.
     * Typed as {@link Object} outside this class, so older Android versions never load RenderNode.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private static final class Backdrop {
        static Object create() {
            return new RenderNode("PikoGlassNavigationBar");
        }

        static void setEffect(Object backdrop, float radiusPx, ColorMatrix color) {
            RenderEffect tone = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(color));
            ((RenderNode) backdrop).setRenderEffect(radiusPx <= 0 ? tone : RenderEffect.createChainEffect(
                    tone, RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)));
        }

        static void record(Object backdrop, View root, View bar, int x, int y, int width, int height,
                           int fill, List<SurfacePatch> surfaces, Paint surfacePaint, Paint framePaint) {
            RenderNode node = (RenderNode) backdrop;
            node.setPosition(0, 0, width, height);
            RecordingCanvas canvas = node.beginRecording(width, height);
            try {
                canvas.drawColor(fill);
                int save = canvas.save();
                canvas.translate(-x, -y);
                drawBehind(canvas, root, bar);
                // Video surfaces punch holes that would show sharp video through the glass: draw
                // their last copied frame there, or a plain fill until the first copy arrives.
                for (SurfacePatch surface : surfaces) {
                    int clip = canvas.save();
                    canvas.clipRect(surface.visible);
                    if (surface.frame != null) {
                        canvas.drawBitmap(surface.frame, null, surface.bounds, framePaint);
                    } else {
                        canvas.drawRect(surface.visible, surfacePaint);
                    }
                    canvas.restoreToCount(clip);
                }
                canvas.restoreToCount(save);
            } finally {
                node.endRecording();
            }
        }

        static void draw(Canvas canvas, Object backdrop, Rect bounds) {
            RenderNode node = (RenderNode) backdrop;
            if (!node.hasDisplayList()) return;
            int save = canvas.save();
            canvas.translate(bounds.left, bounds.top);
            canvas.drawRenderNode(node);
            canvas.restoreToCount(save);
        }

        /**
         * Draws, in root coordinates, every view that Android draws underneath {@code target}.
         * Views drawn above it (later siblings with equal or higher Z) and the target's own subtree
         * are skipped, so the bar never records itself. Leaves the canvas moved: callers restore it.
         */
        private static void drawBehind(Canvas canvas, View root, View target) {
            List<View> chain = new ArrayList<>();
            for (View view = target; view != null; ) {
                chain.add(view);
                if (view == root) break;
                ViewParent parent = view.getParent();
                view = parent instanceof View ? (View) parent : null;
            }
            if (chain.get(chain.size() - 1) != root) return;
            Collections.reverse(chain);

            int start = canvas.save();
            enter(canvas, root, true);
            for (int level = 0; level < chain.size() - 1; level++) {
                ViewGroup parent = (ViewGroup) chain.get(level);
                View branch = chain.get(level + 1);
                float branchZ = branch.getZ();
                int branchIndex = parent.indexOfChild(branch);

                List<View> below = new ArrayList<>();
                for (int i = 0; i < parent.getChildCount(); i++) {
                    View child = parent.getChildAt(i);
                    if (child == branch || child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0f
                            || child instanceof SurfaceView) continue;
                    float z = child.getZ();
                    if (i < branchIndex ? z <= branchZ : z < branchZ) below.add(child);
                }
                // Stable sort keeps index order among equal Z, like ViewGroup's preorder list.
                Collections.sort(below, (a, b) -> Float.compare(a.getZ(), b.getZ()));

                for (View child : below) {
                    int save = canvas.save();
                    enter(canvas, child, false);
                    child.draw(canvas);
                    canvas.restoreToCount(save);
                }
                enter(canvas, branch, true);
            }
            canvas.restoreToCount(start);
        }

        /**
         * Moves the canvas into {@code view}'s content coordinates, as ViewGroup does before drawing a
         * child. Ancestors of the bar are not drawn as a whole, so their own background is drawn on
         * the way when {@code withBackground} is set.
         */
        private static void enter(Canvas canvas, View view, boolean withBackground) {
            canvas.translate(view.getLeft(), view.getTop());
            if (!view.getMatrix().isIdentity()) canvas.concat(view.getMatrix());
            if (withBackground) {
                Drawable background = view.getBackground();
                if (background != null && !(background instanceof GlassDrawable)) background.draw(canvas);
            }
            canvas.translate(-view.getScrollX(), -view.getScrollY());
        }
    }
}
