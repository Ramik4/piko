/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.navigation;

import android.app.Activity;
import android.app.Application;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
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
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.os.Bundle;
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
 * existing display lists of the views behind it. Older versions get a translucent frosted tint.
 * <p>
 * Instagram 456 styles the bar in {@code MainTabUtil.applyTabBarStyle} as FIXED, FLOATING or
 * FIXED_IN_FLOATING_POSITION. Only FLOATING drops the bottom margin of the content containers, so
 * only there content scrolls behind the bar. The bar view then stays full width and its pill is
 * drawn by an {@link InsetDrawable}; the glass keeps those insets. FIXED keeps a solid bar
 * background, which becomes a frosted tint.
 */
@SuppressWarnings("unused")
public final class GlassNavigationBar {
    private static final String MAIN_ACTIVITY = "com.instagram.mainactivity.InstagramMainActivity";

    /** Container ids of the bottom tab bar, most specific first. */
    private static final String[] BAR_IDS = {"tab_bar", "floating_tab_bar", "bottom_tab_bar"};
    /** Individual tab ids, used to find the container if none of {@link #BAR_IDS} resolves. */
    private static final String[] TAB_IDS = {"feed_tab", "profile_tab", "clips_tab", "search_tab"};
    /** Opaque divider/shadow views drawn on top of the bar. */
    private static final String[] SHADOW_IDS = {"tab_bar_shadow", "tab_bar_divider"};
    /** View tag holding the bar's style enum (FIXED, FLOATING, FIXED_IN_FLOATING_POSITION). */
    private static final String STYLE_TAG_ID = "tab_bar_style";

    private static final float BLUR_RADIUS_DP = 26f;
    private static final float SATURATION = 1.45f;
    /** Tint over the blurred backdrop. */
    private static final int TINT_ALPHA_BLUR_LIGHT = 0x99;
    private static final int TINT_ALPHA_BLUR_DARK = 0x85;
    /** Without blur the backdrop is noisy, so the tint stays nearly opaque. */
    private static final int TINT_ALPHA_NO_BLUR = 0xE6;
    /** A solid child at least this share of the bar's width is treated as a background fill. */
    private static final float FILL_WIDTH_RATIO = 0.94f;
    private static final float SHADOW_RADIUS_DP = 3f;
    private static final float SHADOW_OFFSET_DP = 1f;
    private static final int SHADOW_COLOR = 0x1D000000; // Instagram's floating_tab_bar_shadow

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
                public void onActivityDestroyed(@NonNull Activity activity) {
                    Controller controller = controllers.remove(activity);
                    if (controller != null) controller.stop();
                }

                @Override public void onActivityStarted(@NonNull Activity activity) {}
                @Override public void onActivityResumed(@NonNull Activity activity) {}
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

    /**
     * Tracks the tab bar of one main activity and refreshes the glass backdrop before every frame.
     */
    private static final class Controller implements ViewTreeObserver.OnPreDrawListener {
        private final View decor;
        private final int[] barIds;
        private final int[] tabIds;
        private final int[] shadowIds;
        private final int styleTagId;
        private final int[] decorLocation = new int[2];
        private final int[] barLocation = new int[2];

        private View bar;
        private GlassDrawable glass;
        private boolean failed;

        Controller(Activity activity) {
            this.decor = activity.getWindow().getDecorView();
            this.barIds = ids(BAR_IDS);
            this.tabIds = ids(TAB_IDS);
            this.shadowIds = ids(SHADOW_IDS);
            this.styleTagId = id(STYLE_TAG_ID);
        }

        private static int[] ids(String[] names) {
            int[] result = new int[names.length];
            for (int i = 0; i < names.length; i++) result[i] = id(names[i]);
            return result;
        }

        void start() {
            decor.getViewTreeObserver().addOnPreDrawListener(this);
        }

        void stop() {
            ViewTreeObserver observer = decor.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnPreDrawListener(this);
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

                // Instagram restyles the bar on theme and tab changes.
                if (current.getBackground() != glass) adopt(current);

                decor.getLocationInWindow(decorLocation);
                current.getLocationInWindow(barLocation);
                glass.record(decor, current, barLocation[0] - decorLocation[0], barLocation[1] - decorLocation[1]);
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
            glass = new GlassDrawable(view.getResources().getDisplayMetrics().density);
            adopt(view);
            Logger.printDebug(() -> "Glass navigation bar: bound to " + view.getClass().getName());
        }

        /**
         * Puts the glass drawable behind the bar, keeping Instagram's surface color as its tint.
         */
        private void adopt(View view) {
            Drawable original = view.getBackground();
            boolean floating = original instanceof InsetDrawable || isFloatingStyle(view);
            Rect insets = new Rect();
            // The insets place the pill inside the full-width bar. The glass has no padding, so
            // setBackground keeps the padding Instagram set for the tabs.
            if (original instanceof InsetDrawable) original.getPadding(insets);
            else if (floating && original instanceof GlassDrawable) insets.set(((GlassDrawable) original).insets);
            glass.setShape(floating, insets);
            glass.setBaseColor(surfaceColor(original));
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
            for (int id : shadowIds) {
                if (id == 0) continue;
                View shadow = decor.findViewById(id);
                if (shadow != null) shadow.setAlpha(0f);
            }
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
            if (background instanceof GlassDrawable) return ((GlassDrawable) background).baseColor;
            int night = decor.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return night == Configuration.UI_MODE_NIGHT_YES ? Color.BLACK : Color.WHITE;
        }

        /**
         * Fill color of Instagram's obfuscated pill drawable: its only opaque paint.
         */
        @Nullable
        private static Integer opaquePaintColor(@Nullable Drawable drawable) {
            if (drawable == null) return null;
            try {
                for (Field field : drawable.getClass().getDeclaredFields()) {
                    if (field.getType() != Paint.class) continue;
                    field.setAccessible(true);
                    Paint paint = (Paint) field.get(drawable);
                    if (paint != null && paint.getShader() == null && Color.alpha(paint.getColor()) == 0xFF) {
                        return paint.getColor();
                    }
                }
            } catch (Throwable ignored) {
                // Fall back to the theme color.
            }
            return null;
        }
    }

    /**
     * Rounded glass surface: blurred backdrop, surface tint and a thin highlight edge.
     */
    static final class GlassDrawable extends Drawable {
        private final float density;
        private final boolean blur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
        private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** Glass shape inside the bounds; the pill in floating style. */
        private final RectF rect = new RectF();
        private final Rect shape = new Rect();
        final Rect insets = new Rect();
        private final Path clip = new Path();
        @Nullable
        private final Object backdrop; // RenderNode on Android 12+

        int baseColor = Color.WHITE;
        private boolean floating;

        GlassDrawable(float density) {
            this.density = density;
            edgePaint.setStyle(Paint.Style.STROKE);
            edgePaint.setStrokeWidth(Math.max(1f, density * 0.75f));
            shadowPaint.setColor(Color.TRANSPARENT);
            shadowPaint.setShadowLayer(SHADOW_RADIUS_DP * density, 0f, SHADOW_OFFSET_DP * density, SHADOW_COLOR);
            backdrop = blur ? Backdrop.create(BLUR_RADIUS_DP * density) : null;
            setBaseColor(Color.WHITE);
        }

        void setBaseColor(int color) {
            baseColor = color;
            boolean dark = isDark(color);
            int alpha = !blur ? TINT_ALPHA_NO_BLUR : dark ? TINT_ALPHA_BLUR_DARK : TINT_ALPHA_BLUR_LIGHT;
            tintPaint.setColor((color & 0x00FFFFFF) | (alpha << 24));
            edgePaint.setColor(dark ? 0x2EFFFFFF : 0x1F000000);
            invalidateSelf();
        }

        void setShape(boolean floating, Rect insets) {
            this.floating = floating;
            this.insets.set(floating ? insets : new Rect());
            updatePath(getBounds());
            invalidateSelf();
        }

        void record(View root, View bar, int x, int y) {
            if (backdrop != null && !shape.isEmpty()) {
                Backdrop.record(backdrop, root, bar, x + shape.left, y + shape.top,
                        shape.width(), shape.height(), baseColor);
            }
        }

        private static boolean isDark(int color) {
            return (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) < 128;
        }

        private float radius() {
            return floating ? shape.height() / 2f : 0f;
        }

        private void updatePath(Rect bounds) {
            shape.set(bounds.left + insets.left, bounds.top + insets.top,
                    bounds.right - insets.right, bounds.bottom - insets.bottom);
            if (shape.isEmpty()) shape.set(bounds);
            rect.set(shape);
            clip.reset();
            float r = radius();
            clip.addRoundRect(rect, r, r, Path.Direction.CW);
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            updatePath(bounds);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (getBounds().isEmpty() || shape.isEmpty()) return;
            float radius = radius();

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
            if (backdrop != null && canvas.isHardwareAccelerated()) {
                Backdrop.draw(canvas, backdrop, shape);
            }
            canvas.drawRect(shape, tintPaint);
            canvas.restoreToCount(save);

            float half = edgePaint.getStrokeWidth() / 2f;
            if (floating) {
                float r = radius - half;
                canvas.drawRoundRect(rect.left + half, rect.top + half, rect.right - half, rect.bottom - half, r, r, edgePaint);
            } else {
                canvas.drawLine(rect.left, rect.top + half, rect.right, rect.top + half, edgePaint);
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
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private static final class Backdrop {
        static Object create(float radiusPx) {
            RenderNode node = new RenderNode("PikoGlassNavigationBar");
            ColorMatrix saturation = new ColorMatrix();
            saturation.setSaturation(SATURATION);
            node.setRenderEffect(RenderEffect.createChainEffect(
                    RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(saturation)),
                    RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)));
            return node;
        }

        static void record(Object backdrop, View root, View bar, int x, int y, int width, int height, int baseColor) {
            RenderNode node = (RenderNode) backdrop;
            node.setPosition(0, 0, width, height);
            RecordingCanvas canvas = node.beginRecording(width, height);
            try {
                canvas.drawColor(baseColor);
                canvas.translate(-x, -y);
                drawBehind(canvas, root, bar);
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
         * are skipped, so the bar never records itself.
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
