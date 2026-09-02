// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tags;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;
import com.best.deskclock.provider.Tag;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.rarepebble.colorpicker.ColorPickerView;

import java.util.List;

/**
 * Shared add / color / delete UI for alarm tags, used from settings and from alarm edit.
 */
public final class TagManageUi {

    private TagManageUi() {
    }

    /**
     * @param onClosed invoked when the user leaves the manage flow (cancel), not when
     *                 navigating to create / color / delete sub-dialogs
     */
    public static void show(@NonNull Context context, @Nullable Runnable onClosed) {
        TagColorUtils.ensureColorsAssigned(context.getContentResolver());
        final List<Tag> tags = Tag.getTags(context.getContentResolver());

        final MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.mighty_manage_tags_title)
            .setPositiveButton(R.string.mighty_tags_add, (dialog, which) -> showCreate(context, onClosed))
            .setNegativeButton(android.R.string.cancel, (dialog, which) -> {
                if (onClosed != null) {
                    onClosed.run();
                }
            });

        if (tags.isEmpty()) {
            builder.setMessage(R.string.mighty_tags_empty);
            builder.show();
            return;
        }

        final ArrayAdapter<Tag> adapter = new ArrayAdapter<>(context, android.R.layout.simple_list_item_1, tags) {
            @NonNull
            @Override
            public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                final LinearLayout row;
                final TextView label;
                final View swatch;
                if (convertView instanceof LinearLayout) {
                    row = (LinearLayout) convertView;
                    swatch = row.getChildAt(0);
                    label = (TextView) row.getChildAt(1);
                } else {
                    row = new LinearLayout(context);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    final int pad = (int) (16 * context.getResources().getDisplayMetrics().density);
                    row.setPadding(pad, pad / 2, pad, pad / 2);

                    swatch = new View(context);
                    final int size = (int) (20 * context.getResources().getDisplayMetrics().density);
                    final LinearLayout.LayoutParams swatchLp = new LinearLayout.LayoutParams(size, size);
                    swatchLp.setMarginEnd(pad);
                    row.addView(swatch, swatchLp);

                    label = new TextView(context);
                    label.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
                    row.addView(label, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }

                final Tag tag = getItem(position);
                if (tag != null) {
                    label.setText(tag.name);
                    final GradientDrawable circle = new GradientDrawable();
                    circle.setShape(GradientDrawable.OVAL);
                    circle.setColor(TagColorUtils.displayColor(tag));
                    swatch.setBackground(circle);
                }
                return row;
            }
        };

        builder.setAdapter(adapter, (dialog, which) -> showActions(context, tags.get(which), onClosed))
            .show();
    }

    private static void showActions(@NonNull Context context, @NonNull Tag tag,
                                    @Nullable Runnable onClosed) {
        new MaterialAlertDialogBuilder(context)
            .setTitle(tag.name)
            .setItems(new CharSequence[]{
                context.getString(R.string.mighty_tags_change_color),
                context.getString(R.string.mighty_tags_delete)
            }, (dialog, which) -> {
                if (which == 0) {
                    showColorPicker(context, tag, onClosed);
                } else {
                    Tag.deleteTag(context.getContentResolver(), tag.id);
                    CustomToast.show(context, R.string.mighty_tags_deleted);
                    show(context, onClosed);
                }
            })
            .setNegativeButton(android.R.string.cancel, (dialog, which) -> show(context, onClosed))
            .show();
    }

    private static void showColorPicker(@NonNull Context context, @NonNull Tag tag,
                                        @Nullable Runnable onClosed) {
        final ColorPickerView colorPickerView = new ColorPickerView(context);
        colorPickerView.setColor(TagColorUtils.displayColor(tag));
        colorPickerView.showAlpha(false);
        colorPickerView.showHex(true);
        colorPickerView.showPreview(true);

        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.mighty_tags_change_color)
            .setView(colorPickerView)
            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                tag.color = colorPickerView.getColor() | 0xFF000000;
                tag.updatedAt = System.currentTimeMillis();
                tag.updateTag(context.getContentResolver());
                CustomToast.show(context, R.string.mighty_tags_color_updated);
                show(context, onClosed);
            })
            .setNegativeButton(android.R.string.cancel, (dialog, which) -> show(context, onClosed))
            .show();
    }

    private static void showCreate(@NonNull Context context, @Nullable Runnable onClosed) {
        final EditText input = new EditText(context);
        input.setHint(R.string.mighty_tags_add_hint);

        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.mighty_tags_add_title)
            .setView(input)
            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                final String name = input.getText() != null ? input.getText().toString().trim() : "";
                if (!name.isEmpty()) {
                    final Tag tag = new Tag(name, TagColorUtils.nextAutoColor(context.getContentResolver()));
                    tag.addTag(context.getContentResolver());
                    CustomToast.show(context, R.string.mighty_tags_created);
                }
                show(context, onClosed);
            })
            .setNegativeButton(android.R.string.cancel, (dialog, which) -> show(context, onClosed))
            .show();
    }
}
