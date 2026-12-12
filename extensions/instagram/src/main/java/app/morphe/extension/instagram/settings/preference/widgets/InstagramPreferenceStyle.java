/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings.preference.widgets;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.preference.Preference;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.instagram.constants.UI;
import app.morphe.extension.instagram.patches.customise.font.CustomFontContext;
import app.morphe.extension.instagram.settings.ActivityHook;
import app.morphe.extension.shared.ResourceUtils;

public final class InstagramPreferenceStyle {
    static final long NAVIGATION_DRAG_DURATION_MS = 120L;
    private static final String TAG_TITLE = "piko_instagram_pref_title";
    private static final String TAG_SUMMARY = "piko_instagram_pref_summary";
    private static final String TAG_TEXT_COLUMN = "piko_instagram_pref_text_column";
    private static final String TAG_RESULT_CATEGORY = "piko_instagram_search_result_category";
    private static final String TAG_RESULT_CATEGORY_ROW = "piko_instagram_search_result_category_row";
    private static final String TAG_RESULT_CATEGORY_ICON = "piko_instagram_search_result_category_icon";
    private static final String TAG_SWITCH = "piko_instagram_pref_switch";
    private static final String TAG_TRAILING = "piko_instagram_pref_trailing";
    private static final String IGDS_SWITCH_CLASS_NAME =
            "com.instagram.igds.components.switchbutton.IgdsSwitch";

    public static final int TRAILING_NONE = 0;
    public static final int TRAILING_SWITCH = 1;
    public static final int TRAILING_CHEVRON = 2;
    private static final int TRAILING_CHECK = 3;

    private InstagramPreferenceStyle() {
    }

    private static String chevronDrawableName(int layoutDirection) {
        return layoutDirection == View.LAYOUT_DIRECTION_RTL
                ? UI.DRAWABLE_CHEVRON_RIGHT_RTL
                : UI.DRAWABLE_CHEVRON_RIGHT;
    }

    private static int topPaddingDp(int trailingType, boolean hasSummary) {
        return hasSummary || trailingType == TRAILING_SWITCH ? 10 : 15;
    }

    private static int bottomPaddingDp(int trailingType, boolean hasSummary) {
        return hasSummary || trailingType == TRAILING_SWITCH ? 20 : 15;
    }

    public static int dp(Context context, float value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                context.getResources().getDisplayMetrics()
        );
    }

    public static void applyToolbarLayout(
            Context context,
            LinearLayout toolbar,
            ImageView back,
            TextView title,
            boolean isRootSettings
    ) {
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(context, 15), dp(context, 10),
                dp(context, 15), dp(context, 8));
        toolbar.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 70)));

        back.setScaleType(ImageView.ScaleType.CENTER);
        back.setPaddingRelative(0, 0, dp(context, 16), 0);
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                dp(context, 44), dp(context, 44));
        backParams.gravity = Gravity.CENTER_VERTICAL;
        back.setLayoutParams(backParams);

        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, isRootSettings ? 25 : 20);
        title.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        title.setIncludeFontPadding(false);
        title.setMaxLines(1);
        if (!isRootSettings) {
            title.setAutoSizeTextTypeUniformWithConfiguration(
                    18, 20, 1, TypedValue.COMPLEX_UNIT_SP);
        }
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.gravity = Gravity.CENTER_VERTICAL;
        titleParams.leftMargin = dp(context, 7);
        title.setLayoutParams(titleParams);
    }

    /** Matches platform preference dialogs to Instagram's resolved theme. */
    public static Context dialogContext(Context context) {
        int themeRes = UI.isDarkMode()
                ? android.R.style.Theme_DeviceDefault
                : android.R.style.Theme_DeviceDefault_Light;
        return new CustomFontContext(context, themeRes);
    }

    public static int backgroundColor() {
        return UI.getBackgroundColor();
    }

    public static int pressedBackgroundColor() {
        int fallback = UI.getThemedColour("igds_color_secondary_background");
        return ResourceUtils.getColor("igds_elevated_highlight_background", fallback);
    }

    public static int searchBackgroundColor() {
        int themedBackground = backgroundColor();
        int luminance = 299 * Color.red(themedBackground)
                + 587 * Color.green(themedBackground)
                + 114 * Color.blue(themedBackground);
        if (luminance < 128000) {
            return Color.rgb(43, 48, 54);
        }
        return Color.rgb(241, 242, 246);
    }

    public static int primaryTextColor() {
        return UI.getThemedColour("igds_color_primary_text");
    }

    public static int secondaryTextColor() {
        return UI.getThemedColour("igds_color_secondary_text");
    }

    public static int disabledTextColor() {
        return UI.getThemedColour("igds_color_separator");
    }

    private static void alignTextToLocaleStart(TextView textView) {
        textView.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        textView.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
    }

    public static int selectionColor() {
        return ResourceUtils.getColor("igds_primary_button", 0xff0095f6);
    }

    public static void applySystemBarStyle(Activity activity) {
        activity.getWindow().setStatusBarColor(backgroundColor());
        activity.getWindow().setNavigationBarColor(backgroundColor());

        int flags = activity.getWindow().getDecorView().getSystemUiVisibility();
        if (UI.isDarkMode()) {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        activity.getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    public static View createPreferenceView(Context context, int trailingType) {
        return createPreferenceView(context,trailingType,null);
    }

    public static View createPreferenceView(Context context, int trailingType, String iconResName) {
        PreferenceRow row = new PreferenceRow(context, trailingType);
        row.setOrientation(trailingType == TRAILING_SWITCH ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(context, 15), dp(context, 10), dp(context, 15), dp(context, 10));
        row.setBackgroundColor(backgroundColor());
        row.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        if(iconResName!=null){
            row.setIcon(iconResName);
        }

        if (trailingType == TRAILING_SWITCH) {
            LinearLayout titleRow = new LinearLayout(context);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(titleRow, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));
            row.setHighlightView(titleRow);

            TextView title = new TextView(context);
            title.setTag(TAG_TITLE);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            title.setTextColor(primaryTextColor());
            title.setIncludeFontPadding(true);
            title.setSingleLine(false);
            alignTextToLocaleStart(title);
            LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
            );
            titleParams.setMarginEnd(dp(context, 14));
            titleRow.addView(title, titleParams);

            CompoundButton switchView = createNativeSwitch(nativeSwitchContext(context));
            switchView.setClickable(false);
            switchView.setFocusable(false);
            switchView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            switchView.setTag(TAG_SWITCH);
            titleRow.addView(switchView, new LinearLayout.LayoutParams(dp(context, 52), dp(context, 32)));

            TextView summary = new TextView(context);
            summary.setTag(TAG_SUMMARY);
            summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            summary.setTextColor(secondaryTextColor());
            summary.setLineSpacing(dp(context, 1), 1.0f);
            alignTextToLocaleStart(summary);
            summary.setPadding(0, dp(context, 10), 0, 0);
            row.addView(summary, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));

            return row;
        }

        LinearLayout textColumn = new LinearLayout(context);
        textColumn.setTag(TAG_TEXT_COLUMN);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        textColumn.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
        );
        textParams.setMarginEnd(dp(context, 14));
        row.addView(textColumn, textParams);

        TextView title = new TextView(context);
        title.setTag(TAG_TITLE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTextColor(primaryTextColor());
        title.setIncludeFontPadding(true);
        title.setSingleLine(false);
        alignTextToLocaleStart(title);
        textColumn.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        TextView summary = new TextView(context);
        summary.setTag(TAG_SUMMARY);
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        summary.setTextColor(secondaryTextColor());
        summary.setLineSpacing(dp(context, 1), 1.0f);
        alignTextToLocaleStart(summary);
        summary.setPadding(0, dp(context, 10), 0, 0);
        textColumn.addView(summary, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        if (trailingType == TRAILING_CHEVRON) {
            ImageView trailing = new ImageView(context);
            trailing.setTag(TAG_TRAILING);
            UI.setThemedIcon(
                    trailing,
                    chevronDrawableName(
                            context.getResources().getConfiguration().getLayoutDirection()
                    ),
                    "igds_color_secondary_icon"
            );
            trailing.setScaleType(ImageView.ScaleType.CENTER);
            row.addView(trailing, new LinearLayout.LayoutParams(dp(context, 22), dp(context, 34)));
        }

        return row;
    }

    public static View createSearchResultView(Context context) {
        View view = createPreferenceView(context, TRAILING_CHEVRON);

        TextView description = view.findViewWithTag(TAG_SUMMARY);
        if (description != null) {
            description.setMaxLines(2);
            description.setEllipsize(TextUtils.TruncateAt.END);
        }

        LinearLayout textColumn = view.findViewWithTag(TAG_TEXT_COLUMN);
        if (textColumn != null) {
            LinearLayout categoryRow = new LinearLayout(context);
            categoryRow.setTag(TAG_RESULT_CATEGORY_ROW);
            categoryRow.setOrientation(LinearLayout.HORIZONTAL);
            categoryRow.setGravity(Gravity.CENTER_VERTICAL);
            categoryRow.setVisibility(View.GONE);
            textColumn.addView(categoryRow, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));

            ImageView categoryIcon = new ImageView(context);
            categoryIcon.setTag(TAG_RESULT_CATEGORY_ICON);
            categoryIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            categoryIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                    dp(context, 16),
                    dp(context, 16)
            );
            iconParams.setMarginEnd(dp(context, 6));
            categoryRow.addView(categoryIcon, iconParams);

            TextView category = new TextView(context);
            category.setTag(TAG_RESULT_CATEGORY);
            category.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            category.setTextColor(secondaryTextColor());
            category.setIncludeFontPadding(true);
            category.setLineSpacing(dp(context, 1), 1.0f);
            alignTextToLocaleStart(category);
            category.setMaxLines(1);
            category.setEllipsize(TextUtils.TruncateAt.END);
            categoryRow.addView(category, new LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
            ));
        }

        return view;
    }

    public static void bindText(Preference preference, View view) {
        Context context = view.getContext();
        boolean enabled = preference.isEnabled();
        boolean chevron = view instanceof PreferenceRow
                && ((PreferenceRow) view).trailingType == TRAILING_CHEVRON;
        boolean useNormalColors = enabled || chevron;

        TextView title = view.findViewWithTag(TAG_TITLE);
        TextView summary = view.findViewWithTag(TAG_SUMMARY);
        View trailing = view.findViewWithTag(TAG_TRAILING);

        int titleColor = useNormalColors ? primaryTextColor() : disabledTextColor();
        int summaryColor = useNormalColors ? secondaryTextColor() : disabledTextColor();

        if (title != null) {
            title.setText(preference.getTitle());
            title.setTextColor(titleColor);
            title.setEnabled(enabled);
        }

        if (summary != null) {
            CharSequence summaryText = preference.getSummary();
            boolean hasSummary = !TextUtils.isEmpty(summaryText);
            summary.setText(hasSummary ? summaryText : "");
            summary.setVisibility(hasSummary ? View.VISIBLE : View.GONE);
            summary.setTextColor(summaryColor);
            summary.setEnabled(enabled);
            if (view instanceof PreferenceRow) {
                ((PreferenceRow) view).setHasSummary(hasSummary);
            }
        }

        if (trailing != null) {
            trailing.setEnabled(enabled);
            if (trailing instanceof ImageView) {
                int trailingColor = useNormalColors
                        ? UI.getThemedColour("igds_color_secondary_icon")
                        : disabledTextColor();
                ((ImageView) trailing).setColorFilter(new PorterDuffColorFilter(
                        trailingColor,
                        PorterDuff.Mode.SRC_ATOP
                ));
            }
            trailing.invalidate();
        }

        if (chevron) {
            view.setAlpha(enabled ? 1.0f : 0.5f);
        }
        view.setEnabled(enabled);
    }

    public static void bindSearchResult(
            Preference preference,
            View view,
            CharSequence categoryText,
            String categoryIconResourceName
    ) {
        bindText(preference, view);

        Context context = view.getContext();
        TextView description = view.findViewWithTag(TAG_SUMMARY);
        View categoryRow = view.findViewWithTag(TAG_RESULT_CATEGORY_ROW);
        ImageView categoryIcon = view.findViewWithTag(TAG_RESULT_CATEGORY_ICON);
        TextView category = view.findViewWithTag(TAG_RESULT_CATEGORY);
        boolean hasDescription = description != null
                && description.getVisibility() == View.VISIBLE;
        boolean hasCategory = !TextUtils.isEmpty(categoryText);
        boolean hasCategoryIcon = hasCategory
                && !TextUtils.isEmpty(categoryIconResourceName);

        if (categoryRow != null) {
            categoryRow.setVisibility(hasCategory ? View.VISIBLE : View.GONE);
            categoryRow.setPaddingRelative(
                    0,
                    dp(context, hasDescription ? 4 : 10),
                    0,
                    0
            );
        }

        if (categoryIcon != null) {
            categoryIcon.setVisibility(hasCategoryIcon ? View.VISIBLE : View.GONE);
            if (hasCategoryIcon) {
                UI.setThemedIcon(categoryIcon, categoryIconResourceName);
            }
        }

        if (category != null) {
            category.setText(hasCategory ? categoryText : "");
            category.setTextColor(preference.isEnabled()
                    ? secondaryTextColor()
                    : disabledTextColor());
            category.setEnabled(preference.isEnabled());
        }

        if (view instanceof PreferenceRow) {
            PreferenceRow row = (PreferenceRow) view;
            row.setHasSummary(hasDescription || hasCategory);
            int verticalPadding = dp(context, 15);
            row.setPadding(row.getPaddingLeft(), verticalPadding,
                    row.getPaddingRight(), verticalPadding);
        }
    }

    public static void setTrailingVisible(View view, boolean visible) {
        View trailing = view.findViewWithTag(TAG_TRAILING);
        if (trailing != null) {
            trailing.setVisibility(visible ? View.VISIBLE : View.GONE);
            trailing.invalidate();
        }
    }

    public static void bindIcon(View view, String iconResName) {
        if (view instanceof PreferenceRow) {
            ((PreferenceRow) view).setIcon(iconResName);
        }
    }

    public static void setPressedHighlightEnabled(View view, boolean enabled) {
        if (view instanceof PreferenceRow) {
            ((PreferenceRow) view).setPressedHighlightEnabled(enabled);
        }
    }

    public static CompoundButton findSwitch(View view) {
        return view.findViewWithTag(TAG_SWITCH);
    }

    public static View createNavigationCheckRow(
            Context context,
            CharSequence title,
            String iconName,
            boolean checked
    ) {
        PreferenceRow row = new PreferenceRow(context, TRAILING_CHECK);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 56));
        row.setPadding(dp(context, 12), dp(context, 4), dp(context, 8), dp(context, 4));

        CheckBox checkBox = new CheckBox(context);
        checkBox.setClickable(false);
        checkBox.setFocusable(false);
        checkBox.setGravity(Gravity.CENTER);
        checkBox.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        checkBox.setChecked(checked);
        row.addView(checkBox, new LinearLayout.LayoutParams(dp(context, 32), dp(context, 48)));

        ImageView iconView = new ImageView(context);
        UI.setThemedIcon(iconView, iconName);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                dp(context, 24),
                dp(context, 24)
        );
        iconParams.setMarginStart(dp(context, 8));
        iconParams.setMarginEnd(dp(context, 12));
        row.addView(iconView, iconParams);

        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        titleView.setTextColor(primaryTextColor());
        titleView.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.MATCH_PARENT,
                1f
        );
        titleParams.setMarginEnd(dp(context, 8));
        row.addView(titleView, titleParams);
        row.setHighlightView(titleView);

        FrameLayout dragTarget = new FrameLayout(context);
        dragTarget.setTag(TAG_TRAILING);
        dragTarget.setContentDescription(title);
        DragHandleView dragIcon = new DragHandleView(context);
        dragIcon.setAlpha(0.72f);
        FrameLayout.LayoutParams dragIconParams = new FrameLayout.LayoutParams(
                dp(context, 24),
                dp(context, 24),
                Gravity.CENTER
        );
        dragTarget.addView(dragIcon, dragIconParams);
        row.addView(dragTarget, new LinearLayout.LayoutParams(
                dp(context, 48),
                dp(context, 48)
        ));

        row.setSwitchAccessibilityChecked(checked);
        row.setContentDescription(title);

        return row;
    }

    public static boolean isNavigationDragHandleHit(View row, float rawX, float rawY) {
        View dragTarget = row.findViewWithTag(TAG_TRAILING);
        if (dragTarget == null || dragTarget.getVisibility() != View.VISIBLE) {
            return false;
        }
        int[] location = new int[2];
        dragTarget.getLocationOnScreen(location);
        return rawX >= location[0]
                && rawX < location[0] + dragTarget.getWidth()
                && rawY >= location[1]
                && rawY < location[1] + dragTarget.getHeight();
    }

    public static void setNavigationRowDragging(
            View view,
            boolean dragging,
            boolean animate
    ) {
        if (view instanceof PreferenceRow
                && ((PreferenceRow) view).trailingType == TRAILING_CHECK) {
            ((PreferenceRow) view).setDragState(dragging, animate);
        }
    }

    public static void setNativeSwitchChecked(
            CompoundButton switchView,
            boolean checked,
            boolean animate
    ) {
        themeSwitch(switchView, UI.isDarkMode());
        if (!animate || switchView.isChecked() == checked) {
            switchView.setChecked(checked);
            return;
        }

        try {
            switchView.getClass()
                    .getMethod("setCheckedAnimated", boolean.class)
                    .invoke(switchView, checked);
        } catch (ReflectiveOperationException ignored) {
            switchView.setChecked(checked);
        }
    }

    private static Context nativeSwitchContext(Context context) {
        Configuration overrideConfiguration = new Configuration();
        overrideConfiguration.uiMode = UI.isDarkMode()
                ? Configuration.UI_MODE_NIGHT_YES
                : Configuration.UI_MODE_NIGHT_NO;

        ContextThemeWrapper switchContext = new ContextThemeWrapper(context, 0);
        switchContext.applyOverrideConfiguration(overrideConfiguration);
        switchContext.getTheme().setTo(context.getTheme());
        return switchContext;
    }

    public static boolean useMaterialSwitchStyle(View view, boolean original) {
        Context context = view.getContext();
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity && ActivityHook.isPiko((Activity) context)) {
                return true;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        if (context instanceof Activity && ActivityHook.isPiko((Activity) context)) {
            return true;
        }
        return original;
    }

    /** Colors of Instagram's switch, from its day and night drawables. */
    private static final int[] SWITCH_DAY = {0xff0c1014, 0xffffffff, 0xffdcdfe4, 0xff888b92, 0xff6f7680};
    private static final int[] SWITCH_NIGHT = {0xffdcdfe4, 0xff0c1014, 0xff5f636c, 0xffa2a9b3, 0xffa3aab4};

    /**
     * Gives the switch the look of the settings screen's theme. Instagram can run dark while the
     * device is light, and the switch then loads its drawables for the device's theme whatever
     * configuration its context asks for: its checked track is black by day and vanishes on the
     * dark screen. Its drawables are then redrawn in the screen's theme, keeping their shapes.
     * The checked and unchecked parts are told apart by shape, which both themes share: the
     * unchecked track has a border, and the checked handle is the larger one.
     */
    private static void themeSwitch(CompoundButton switchView, boolean dark) {
        try {
            List<Field> fields = new ArrayList<>();
            List<Drawable> drawables = new ArrayList<>();
            int trackWidth = 0;
            for (Class<?> type = switchView.getClass(); type != null && type != CompoundButton.class; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (field.getType() != Drawable.class || Modifier.isStatic(field.getModifiers())) continue;
                    field.setAccessible(true);
                    Drawable drawable = (Drawable) field.get(switchView);
                    if (drawable == null || drawable.getIntrinsicWidth() <= 0 || drawable.getIntrinsicHeight() <= 0) continue;
                    if (drawable instanceof SwitchPart) { diag(switchView, dark, "R1"); return; }
                    fields.add(field);
                    drawables.add(drawable);
                    trackWidth = Math.max(trackWidth, drawable.getIntrinsicWidth());
                }
            }
            int selectedTrack = -1, unselectedTrack = -1, selectedHandle = -1, unselectedHandle = -1;
            int firstHandle = -1, secondHandle = -1;
            for (int i = 0; i < drawables.size(); i++) {
                if (drawables.get(i).getIntrinsicWidth() == trackWidth) {
                    if (hasBorder(drawables.get(i))) {
                        if (unselectedTrack >= 0) { diag(switchView, dark, "R2"); return; }
                        unselectedTrack = i;
                    } else {
                        if (selectedTrack >= 0) { diag(switchView, dark, "R3"); return; }
                        selectedTrack = i;
                    }
                } else if (firstHandle < 0) {
                    firstHandle = i;
                } else if (secondHandle < 0) {
                    secondHandle = i;
                } else {
                    { diag(switchView, dark, "R4"); return; }
                }
            }
            if (selectedTrack < 0 || unselectedTrack < 0 || secondHandle < 0) { diag(switchView, dark, "R5"); return; }
            float firstArea = opaqueArea(drawables.get(firstHandle));
            float secondArea = opaqueArea(drawables.get(secondHandle));
            if (firstArea == secondArea) { diag(switchView, dark, "R6"); return; }
            selectedHandle = firstArea > secondArea ? firstHandle : secondHandle;
            unselectedHandle = firstArea > secondArea ? secondHandle : firstHandle;

            // The day drawables' checked track is dark, the night ones' light.
            boolean dayDrawables = Color.luminance(centerColor(drawables.get(selectedTrack))) < 0.5f;
            if (dayDrawables != dark) { diag(switchView, dark, "R7"); return; }

            int[] colors = dark ? SWITCH_NIGHT : SWITCH_DAY;
            Drawable track = drawables.get(unselectedTrack);
            set(switchView, fields.get(selectedTrack), SwitchPart.track(drawables.get(selectedTrack), colors[0], 0, 0));
            set(switchView, fields.get(unselectedTrack), SwitchPart.track(track, colors[2], colors[3], borderWidth(track)));
            set(switchView, fields.get(selectedHandle), SwitchPart.handle(drawables.get(selectedHandle), colors[1]));
            set(switchView, fields.get(unselectedHandle), SwitchPart.handle(drawables.get(unselectedHandle), colors[4]));
            switchView.invalidate();
            diag(switchView, dark, "REPLACED");
        } catch (Throwable ignored) {
            diag(switchView, dark, "EXC " + ignored);
            // Keep Instagram's drawables.
        }
    }


    // TEMP diagnostic, not for the PR.
    private static final StringBuilder DIAG = new StringBuilder();
    private static int diagCalls;
    private static boolean diagScheduled;
    private static java.lang.ref.WeakReference<CompoundButton> diagFirst;

    private static String describeFields(CompoundButton v) {
        StringBuilder sb = new StringBuilder();
        for (Class<?> t = v.getClass(); t != null && t != View.class; t = t.getSuperclass()) {
            sb.append("[").append(t.getName()).append("]\n");
            for (Field f : t.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (!Drawable.class.isAssignableFrom(f.getType()) && f.getType() != Object.class) continue;
                try {
                    f.setAccessible(true);
                    Object o = f.get(v);
                    sb.append(" ").append(f.getName()).append(":").append(f.getType().getSimpleName()).append("=");
                    if (o instanceof Drawable) {
                        Drawable d = (Drawable) o;
                        sb.append(o.getClass().getSimpleName()).append(" ").append(d.getIntrinsicWidth()).append("x").append(d.getIntrinsicHeight());
                        if (d.getIntrinsicWidth() > 0 && d.getIntrinsicHeight() > 0 && !(d instanceof SwitchPart)) {
                            sb.append(" c#").append(Integer.toHexString(centerColor(d))).append(" b").append(borderWidth(d));
                        }
                    } else {
                        sb.append(o == null ? "null" : o.getClass().getSimpleName());
                    }
                    sb.append("\n");
                } catch (Throwable e) {
                    sb.append(" ").append(f.getName()).append(" ERR ").append(e).append("\n");
                }
            }
        }
        return sb.toString();
    }

    private static void diag(CompoundButton v, boolean dark, String reason) {
        try {
            diagCalls++;
            if (diagCalls <= 3) {
                int ctxMode = v.getContext().getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
                int appMode = v.getContext().getApplicationContext().getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
                DIAG.append("#").append(diagCalls).append(" ").append(reason).append(" dark=").append(dark)
                        .append(" ctx=").append(ctxMode).append(" app=").append(appMode)
                        .append(" checked=").append(v.isChecked()).append("\n");
                if (diagCalls == 1) {
                    DIAG.append(describeFields(v));
                    diagFirst = new java.lang.ref.WeakReference<>(v);
                }
            }
            if (diagScheduled) return;
            diagScheduled = true;
            v.postDelayed(() -> {
                try {
                    CompoundButton first = diagFirst == null ? null : diagFirst.get();
                    String later = first == null ? "first gone" : describeFields(first);
                    Context c = v.getContext();
                    while (c instanceof ContextWrapper && !(c instanceof Activity)) c = ((ContextWrapper) c).getBaseContext();
                    if (!(c instanceof Activity)) return;
                    String text = DIAG + "calls=" + diagCalls + "\n--- 2s later ---\n" + later;
                    android.widget.TextView tv = new android.widget.TextView(c);
                    tv.setText(text);
                    tv.setTextSize(11);
                    tv.setTextIsSelectable(true);
                    tv.setPadding(30, 30, 30, 30);
                    android.widget.ScrollView sv = new android.widget.ScrollView(c);
                    sv.addView(tv);
                    new android.app.AlertDialog.Builder(c).setTitle("Switch diag").setView(sv).setPositiveButton("OK", null).show();
                } catch (Throwable ignored) {
                }
            }, 2000);
        } catch (Throwable ignored) {
        }
    }

    private static void set(CompoundButton switchView, Field field, Drawable replacement) throws IllegalAccessException {
        Drawable current = (Drawable) field.get(switchView);
        replacement.setBounds(current.getBounds());
        replacement.setAlpha(current.getAlpha());
        field.set(switchView, replacement);
    }

    /** Whether the edge of the drawable, down its middle from the top, differs from its center. */
    private static boolean hasBorder(Drawable drawable) {
        return borderWidth(drawable) >= 2;
    }

    /** Width in pixels of the drawable's border down its middle from the top, 0 for none. */
    private static int borderWidth(Drawable drawable) {
        Bitmap bitmap = render(drawable);
        try {
            int x = bitmap.getWidth() / 2;
            int center = bitmap.getHeight() / 2;
            int fillColor = bitmap.getPixel(x, center) | 0xff000000;
            int top = -1;
            for (int y = 0; y < center; y++) {
                int pixel = bitmap.getPixel(x, y);
                if (top < 0) {
                    if (Color.alpha(pixel) < 200) continue;
                    top = y;
                }
                if (colorDistance(pixel | 0xff000000, fillColor) <= 48) return y - top;
            }
            return 0;
        } finally {
            bitmap.recycle();
        }
    }

    private static int opaqueArea(Drawable drawable) {
        Bitmap bitmap = render(drawable);
        try {
            int width = bitmap.getWidth();
            int height = bitmap.getHeight();
            int[] pixels = new int[width * height];
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
            int area = 0;
            for (int pixel : pixels) {
                if (Color.alpha(pixel) > 128) area++;
            }
            return area;
        } finally {
            bitmap.recycle();
        }
    }

    /** Bounds of the drawable's opaque pixels, at its intrinsic size. */
    private static RectF opaqueBounds(Drawable drawable) {
        Bitmap bitmap = render(drawable);
        try {
            int width = bitmap.getWidth();
            int height = bitmap.getHeight();
            int left = width, top = height, right = -1, bottom = -1;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (Color.alpha(bitmap.getPixel(x, y)) <= 128) continue;
                    left = Math.min(left, x);
                    top = Math.min(top, y);
                    right = Math.max(right, x);
                    bottom = Math.max(bottom, y);
                }
            }
            if (right < 0) return new RectF(0, 0, width, height);
            return new RectF(left, top, right + 1, bottom + 1);
        } finally {
            bitmap.recycle();
        }
    }

    private static int centerColor(Drawable drawable) {
        Bitmap bitmap = render(drawable);
        int color = bitmap.getPixel(bitmap.getWidth() / 2, bitmap.getHeight() / 2);
        bitmap.recycle();
        return color;
    }

    private static Bitmap render(Drawable drawable) {
        int width = drawable.getIntrinsicWidth();
        int height = drawable.getIntrinsicHeight();
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Rect bounds = new Rect(drawable.getBounds());
        int alpha = drawable.getAlpha();
        drawable.setAlpha(255);
        drawable.setBounds(0, 0, width, height);
        drawable.draw(new Canvas(bitmap));
        drawable.setBounds(bounds);
        drawable.setAlpha(alpha);
        return bitmap;
    }

    private static int colorDistance(int a, int b) {
        return Math.abs(Color.alpha(a) - Color.alpha(b)) + Math.abs(Color.red(a) - Color.red(b))
                + Math.abs(Color.green(a) - Color.green(b)) + Math.abs(Color.blue(a) - Color.blue(b));
    }

    /** A part of the switch redrawn in the screen's theme, in the shape of Instagram's part. */
    private static final class SwitchPart extends Drawable {
        private final int width;
        private final int height;
        private final RectF shape;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float borderWidth;
        private final int fillAlpha;
        private final int borderAlpha;
        private final RectF drawn = new RectF();

        private SwitchPart(Drawable original, int fillColor, int borderColor, float borderWidth) {
            this.width = original.getIntrinsicWidth();
            this.height = original.getIntrinsicHeight();
            this.shape = opaqueBounds(original);
            this.borderWidth = borderWidth;
            fill.setColor(fillColor);
            border.setColor(borderColor);
            border.setStyle(Paint.Style.STROKE);
            fillAlpha = Color.alpha(fillColor);
            borderAlpha = Color.alpha(borderColor);
        }

        static SwitchPart track(Drawable original, int fillColor, int borderColor, int borderWidth) {
            return new SwitchPart(original, fillColor, borderColor, borderWidth);
        }

        static SwitchPart handle(Drawable original, int color) {
            return new SwitchPart(original, color, 0, 0);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            float scaleX = bounds.width() / (float) width;
            float scaleY = bounds.height() / (float) height;
            drawn.set(bounds.left + shape.left * scaleX, bounds.top + shape.top * scaleY,
                    bounds.left + shape.right * scaleX, bounds.top + shape.bottom * scaleY);
            float radius = Math.min(drawn.width(), drawn.height()) / 2f;
            canvas.drawRoundRect(drawn, radius, radius, fill);
            if (borderWidth <= 0) return;
            float stroke = borderWidth * scaleY;
            border.setStrokeWidth(stroke);
            drawn.inset(stroke / 2f, stroke / 2f);
            radius = Math.min(drawn.width(), drawn.height()) / 2f;
            canvas.drawRoundRect(drawn, radius, radius, border);
        }

        @Override
        public int getIntrinsicWidth() {
            return width;
        }

        @Override
        public int getIntrinsicHeight() {
            return height;
        }

        @Override
        public void setAlpha(int alpha) {
            fill.setAlpha(fillAlpha * alpha / 255);
            border.setAlpha(borderAlpha * alpha / 255);
            invalidateSelf();
        }

        @Override
        public int getAlpha() {
            return fill.getAlpha() * 255 / Math.max(1, fillAlpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            fill.setColorFilter(colorFilter);
            border.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    private static CompoundButton createNativeSwitch(Context context) {
        try {
            CompoundButton switchView = Class
                    .forName(IGDS_SWITCH_CLASS_NAME, true, context.getClassLoader())
                    .asSubclass(CompoundButton.class)
                    .getConstructor(Context.class)
                    .newInstance(context);
            themeSwitch(switchView, UI.isDarkMode());
            return switchView;
        } catch (ReflectiveOperationException | ClassCastException exception) {
            throw new IllegalStateException("Unable to create Instagram's IgdsSwitch", exception);
        }
    }

    public static void bindSwitchAccessibility(View view, boolean checked) {
        if (view instanceof PreferenceRow) {
            ((PreferenceRow) view).setSwitchAccessibilityChecked(checked);
        }
    }

    public static boolean consumeSwitchClickAllowed(View view) {
        if (view instanceof PreferenceRow) {
            return ((PreferenceRow) view).consumeSwitchClickAllowed();
        }
        return true;
    }

    private static class PreferenceRow extends LinearLayout {
        private final Paint pressedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect switchHitRect = new Rect();
        private final int trailingType;
        private View highlightView;
        private boolean pressedHighlightEnabled;
        private boolean pressedHighlightAllowed;
        private boolean switchClickAllowed = true;
        private boolean drawPressedHighlight;
        private boolean drawDragHighlight;
        private int dragOverlayColor;
        private boolean switchAccessibilityChecked;
        private ImageView iconView;


        PreferenceRow(Context context, int trailingType) {
            this(context, trailingType, null);
        }

        PreferenceRow(Context context, int trailingType, String iconResName) {
            super(context);
            this.trailingType = trailingType;
            setOrientation(LinearLayout.HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setWillNotDraw(false);
            if (trailingType == TRAILING_CHECK) {
                setOutlineProvider(ViewOutlineProvider.BOUNDS);
                setClipToOutline(false);
            }
        }

        private void initIconView(Context context) {
            iconView = new ImageView(context);

            int iconSize = dp(context, 24);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(iconSize, iconSize);

            params.setMarginStart(dp(context, 16));
            params.setMarginEnd(dp(context, 16));
            iconView.setLayoutParams(params);

            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            addView(iconView, 0);
        }

        void setIcon(String iconResName) {
            int horizontalPadding = dp(getContext(), iconResName != null ? 10 : 15);
            setPadding(horizontalPadding, getPaddingTop(), horizontalPadding, getPaddingBottom());
            if (iconResName == null) {
                if (iconView != null) {
                    iconView.setImageDrawable(null);
                    iconView.setVisibility(View.GONE);
                }
                return;
            }
            if (iconView == null) {
                initIconView(getContext());
            }
            UI.setThemedIcon(iconView, iconResName);
            iconView.setVisibility(View.VISIBLE);
        }

        void setHighlightView(View highlightView) {
            this.highlightView = highlightView;
            pressedHighlightEnabled = true;
        }

        void setPressedHighlightEnabled(boolean enabled) {
            pressedHighlightEnabled = enabled;
            if (!enabled) {
                pressedHighlightAllowed = false;
                setDrawPressedHighlight(false);
            }
        }

        void setSwitchAccessibilityChecked(boolean checked) {
            switchAccessibilityChecked = checked;
        }

        void setDragState(boolean dragging, boolean animateState) {
            drawDragHighlight = dragging;
            dragOverlayColor = UI.isDarkMode() ? 0xff3f3f3f : 0x0d000000;
            if (dragging && !UI.isDarkMode()) {
                TypedArray colors = getContext().obtainStyledAttributes(
                        new int[]{android.R.attr.colorBackgroundFloating}
                );
                setBackgroundColor(colors.getColor(0, backgroundColor()) | 0xff000000);
                colors.recycle();
            } else {
                setBackground(null);
            }
            invalidate();

            animate().cancel();
            float translationZ = dragging
                    ? dp(getContext(), 5f) : 0f;
            if (animateState) {
                animate()
                        .translationZ(translationZ)
                        .setDuration(NAVIGATION_DRAG_DURATION_MS)
                        .start();
            } else {
                setTranslationZ(translationZ);
            }
        }

        void setHasSummary(boolean hasSummary) {
            int topPadding = dp(getContext(), topPaddingDp(trailingType, hasSummary));
            int bottomPadding = dp(getContext(), bottomPaddingDp(trailingType, hasSummary));
            setMinimumHeight(dp(getContext(), hasSummary ? 80 : 64));
            setPadding(getPaddingLeft(), topPadding, getPaddingRight(), bottomPadding);
        }

        @Override
        public void onInitializeAccessibilityEvent(AccessibilityEvent event) {
            super.onInitializeAccessibilityEvent(event);
            if (trailingType == TRAILING_SWITCH || trailingType == TRAILING_CHECK) {
                event.setClassName(trailingType == TRAILING_SWITCH
                        ? "android.widget.Switch"
                        : "android.widget.CheckBox");
                event.setChecked(switchAccessibilityChecked);
            }
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (trailingType == TRAILING_SWITCH || trailingType == TRAILING_CHECK) {
                info.setClassName(trailingType == TRAILING_SWITCH
                        ? "android.widget.Switch"
                        : "android.widget.CheckBox");
                info.setCheckable(true);
                info.setChecked(switchAccessibilityChecked);
            }
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                pressedHighlightAllowed = shouldDrawPressedHighlight(event.getX(), event.getY());
                switchClickAllowed = shouldHandleSwitchClick(event.getY());
            } else if (action == MotionEvent.ACTION_CANCEL) {
                pressedHighlightAllowed = false;
                setDrawPressedHighlight(false);
            }
            return super.dispatchTouchEvent(event);
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            setDrawPressedHighlight(pressed && pressedHighlightAllowed);
            if (!pressed) {
                pressedHighlightAllowed = false;
            }
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            if (drawPressedHighlight || drawDragHighlight) {
                pressedPaint.setStyle(Paint.Style.FILL);
                pressedPaint.setColor(
                        drawDragHighlight ? dragOverlayColor : pressedBackgroundColor()
                );
                int top = highlightTop();
                int bottom = highlightBottom();
                canvas.drawRect(0, top, getWidth(), bottom, pressedPaint);
            }
            super.dispatchDraw(canvas);
        }

        private boolean shouldDrawPressedHighlight(float x, float y) {
            if (!pressedHighlightEnabled || !isEnabled()) {
                return false;
            }

            if (trailingType != TRAILING_SWITCH) {
                return true;
            }

            if (highlightView == null || y < highlightTop() || y > highlightBottom()) {
                return false;
            }

            // Highlight the switch row when its text area is pressed, but never when the
            // switch itself is tapped; the switch provides its own touch feedback.
            View excludedView = findViewWithTag(TAG_SWITCH);
            if (excludedView == null) {
                return true;
            }

            int horizontalSlop = dp(getContext(), 10);
            int verticalSlop = dp(getContext(), 3);
            switchHitRect.set(0, 0, excludedView.getWidth(), excludedView.getHeight());
            offsetDescendantRectToMyCoords(excludedView, switchHitRect);
            switchHitRect.inset(-horizontalSlop, -verticalSlop);
            return !switchHitRect.contains(Math.round(x), Math.round(y));
        }

        private boolean shouldHandleSwitchClick(float y) {
            return trailingType != TRAILING_SWITCH || highlightView == null || (y >= highlightTop() && y <= highlightBottom());
        }

        private boolean consumeSwitchClickAllowed() {
            boolean allowed = switchClickAllowed;
            switchClickAllowed = true;
            return allowed;
        }

        private int highlightTop() {
            if (highlightView == null) {
                return 0;
            }
            return Math.max(0, highlightView.getTop() - dp(getContext(), 10));
        }

        private int highlightBottom() {
            if (highlightView == null) {
                return getHeight();
            }
            return Math.min(getHeight(), highlightView.getBottom() + dp(getContext(), 10));
        }

        private void setDrawPressedHighlight(boolean drawPressedHighlight) {
            if (this.drawPressedHighlight == drawPressedHighlight) {
                return;
            }
            this.drawPressedHighlight = drawPressedHighlight;
            invalidate();
        }
    }

    private static final class DragHandleView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        DragHandleView(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);

            float lineWidth = dp(getContext(), 16f);
            float stroke = dp(getContext(), 2f);
            float left = (getWidth() - lineWidth) / 2.0f;
            float right = left + lineWidth;
            float radius = stroke / 2.0f;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(secondaryTextColor());
            for (int line = 0; line < 3; line++) {
                float centerY = dp(
                        getContext(),
                        8f + 4f * line
                );
                canvas.drawRoundRect(
                        left,
                        centerY - radius,
                        right,
                        centerY + radius,
                        radius,
                        radius,
                        paint
                );
            }
        }
    }
}
