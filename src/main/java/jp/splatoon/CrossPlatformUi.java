package jp.splatoon;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Unified cross-platform UI engine ("MonaUI"-style abstraction):
 * <ul>
 *   <li><b>Java Edition</b>: renders via Paper 26.1.2 native Dialog API (buttons, item preview,
 *       text input, sliders, checkboxes, dropdowns, scrolling).</li>
 *   <li><b>Bedrock Edition (Geyser + Floodgate)</b>: renders via Cumulus native Bedrock Forms
 *       (SimpleForm with 3D-rendered weapon icons / CustomForm with sliders, toggles, dropdowns),
 *       resolved reflectively so Floodgate stays optional.</li>
 * </ul>
 */
public final class CrossPlatformUi {

    private static final ClickCallback.Options CALLBACK_OPTIONS = ClickCallback.Options.builder()
            .uses(1)
            .lifetime(Duration.ofMinutes(10))
            .build();

    private final SplatoonPlugin plugin;
    private boolean cumulusAvailable;
    private Method fgGetInstance;
    private Method fgSendForm;
    private Class<?> simpleFormClass;
    private Class<?> customFormClass;
    private Class<?> formImageTypeClass;
    private Object imageTypePath;

    public CrossPlatformUi(SplatoonPlugin plugin) {
        this.plugin = plugin;
        refreshCumulus();
    }

    public void refreshCumulus() {
        if (cumulusAvailable) {
            return;
        }
        try {
            Class<?> fgClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Class<?> formClass = Class.forName("org.geysermc.cumulus.form.Form");
            fgGetInstance = fgClass.getMethod("getInstance");
            fgSendForm = fgClass.getMethod("sendForm", UUID.class, formClass);
            simpleFormClass = Class.forName("org.geysermc.cumulus.form.SimpleForm");
            customFormClass = Class.forName("org.geysermc.cumulus.form.CustomForm");
            formImageTypeClass = Class.forName("org.geysermc.cumulus.util.FormImage$Type");
            imageTypePath = Enum.valueOf((Class<Enum>) formImageTypeClass, "PATH");
            cumulusAvailable = true;
        } catch (Throwable ignored) {
            cumulusAvailable = false;
        }
    }

    public boolean cumulusAvailable() {
        return cumulusAvailable;
    }

    // ------------------------------------------------------------------
    // Unified UI screen models
    // ------------------------------------------------------------------

    public record MenuButton(
            String label,
            NamedTextColor color,
            String tooltip,
            String bedrockIconPath,
            Consumer<Player> onClick) {
    }

    public record MenuScreen(
            String title,
            NamedTextColor titleColor,
            List<String> lines,
            ItemStack previewItem,
            String previewDescription,
            int columns,
            List<MenuButton> buttons,
            String exitLabel,
            Consumer<Player> onExit,
            Consumer<Player> chestFallback) {
    }

    public sealed interface FormField permits TextField, SliderField, ToggleField, DropdownField {
        String key();
        String label();
    }

    public record TextField(String key, String label, String initial, int maxLength) implements FormField {
    }

    public record SliderField(String key, String label, float min, float max, float step, float initial) implements FormField {
    }

    public record ToggleField(String key, String label, boolean initial) implements FormField {
    }

    public record DropdownField(String key, String label, List<String> ids, List<String> labels, int initialIndex)
            implements FormField {
    }

    public static final class FormValues {
        private final Map<String, Object> values;

        public FormValues(Map<String, Object> values) {
            this.values = values;
        }

        public String text(String key, String fallback) {
            Object v = values.get(key);
            return v instanceof String s ? s : fallback;
        }

        public float number(String key, float fallback) {
            Object v = values.get(key);
            return v instanceof Number n ? n.floatValue() : fallback;
        }

        public boolean bool(String key, boolean fallback) {
            Object v = values.get(key);
            return v instanceof Boolean b ? b : fallback;
        }
    }

    public record FormScreen(
            String title,
            NamedTextColor titleColor,
            List<String> lines,
            List<FormField> fields,
            String submitLabel,
            String cancelLabel,
            BiConsumer<Player, FormValues> onSubmit,
            Consumer<Player> onCancel,
            Consumer<Player> chestFallback) {
    }

    // ------------------------------------------------------------------
    // Open dispatch (auto-detects Java Dialog vs Bedrock Cumulus Form)
    // ------------------------------------------------------------------

    public void openMenu(Player player, MenuScreen screen) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (plugin.bedrock().isBedrock(player)) {
            refreshCumulus();
            if (cumulusAvailable && sendBedrockMenu(player, screen)) {
                return;
            }
            if (screen.chestFallback() != null) {
                screen.chestFallback().accept(player);
                return;
            }
        }
        Dialog dialog = buildJavaMenuDialog(screen, useCustomHudFont(player));
        player.showDialog(dialog);
    }

    public void openForm(Player player, FormScreen screen) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (plugin.bedrock().isBedrock(player)) {
            refreshCumulus();
            if (cumulusAvailable && sendBedrockForm(player, screen)) {
                return;
            }
            if (screen.chestFallback() != null) {
                screen.chestFallback().accept(player);
                return;
            }
        }
        Dialog dialog = buildJavaFormDialog(screen, useCustomHudFont(player));
        player.showDialog(dialog);
    }

    private boolean useCustomHudFont(Player player) {
        return plugin.settings().uiCustomHudFont && !plugin.bedrock().isBedrock(player);
    }

    // ------------------------------------------------------------------
    // Java Edition: Paper 26.1.2 Dialog API
    // ------------------------------------------------------------------

    public Dialog buildJavaMenuDialog(MenuScreen screen, boolean customFont) {
        Component titleComp = Component.empty().font(CustomHud.DEFAULT_FONT);
        if (customFont) {
            titleComp = titleComp.append(CustomHud.logo(true))
                    .append(Component.text(" ").font(CustomHud.DEFAULT_FONT));
        }
        titleComp = titleComp.append(Component.text(screen.title(), screen.titleColor(), TextDecoration.BOLD)
                .font(CustomHud.DEFAULT_FONT));

        List<DialogBody> bodies = new ArrayList<>();
        if (screen.previewItem() != null) {
            DialogBody itemBody = DialogBody.item(screen.previewItem())
                    .description(DialogBody.plainMessage(
                            Component.text(screen.previewDescription() == null ? "" : screen.previewDescription(),
                                    NamedTextColor.WHITE)))
                    .showTooltip(true)
                    .showDecorations(false)
                    .build();
            bodies.add(itemBody);
        }
        if (screen.lines() != null && !screen.lines().isEmpty()) {
            Component combined = Component.empty();
            for (int i = 0; i < screen.lines().size(); i++) {
                if (i > 0) combined = combined.append(Component.newline());
                combined = combined.append(Component.text(screen.lines().get(i), NamedTextColor.GRAY));
            }
            bodies.add(DialogBody.plainMessage(combined, 320));
        }

        List<ActionButton> actionButtons = new ArrayList<>();
        int width = screen.columns() >= 2 ? 150 : 240;
        for (MenuButton btn : screen.buttons()) {
            ActionButton.Builder ab = ActionButton.builder(
                    Component.text(btn.label(), btn.color() == null ? NamedTextColor.WHITE : btn.color(),
                            TextDecoration.BOLD))
                    .width(width);
            if (btn.tooltip() != null && !btn.tooltip().isBlank()) {
                ab.tooltip(Component.text(btn.tooltip(), NamedTextColor.GRAY));
            }
            ab.action(DialogAction.customClick((view, audience) -> {
                if (audience instanceof Player p && btn.onClick() != null) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (p.isOnline()) btn.onClick().accept(p);
                    });
                }
            }, CALLBACK_OPTIONS));
            actionButtons.add(ab.build());
        }

        ActionButton exitBtn = ActionButton.builder(
                Component.text(screen.exitLabel() == null ? "閉じる" : screen.exitLabel(), NamedTextColor.RED))
                .width(140)
                .action(screen.onExit() == null ? null : DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (p.isOnline()) screen.onExit().accept(p);
                        });
                    }
                }, CALLBACK_OPTIONS))
                .build();

        DialogBase base = DialogBase.builder(titleComp)
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(bodies)
                .build();

        DialogType type = DialogType.multiAction(actionButtons)
                .columns(Math.max(1, Math.min(3, screen.columns())))
                .exitAction(exitBtn)
                .build();

        return Dialog.create(factory -> factory.empty().base(base).type(type));
    }

    public Dialog buildJavaFormDialog(FormScreen screen, boolean customFont) {
        Component titleComp = Component.empty().font(CustomHud.DEFAULT_FONT);
        if (customFont) {
            titleComp = titleComp.append(CustomHud.logo(true))
                    .append(Component.text(" ").font(CustomHud.DEFAULT_FONT));
        }
        titleComp = titleComp.append(Component.text(screen.title(), screen.titleColor(), TextDecoration.BOLD)
                .font(CustomHud.DEFAULT_FONT));

        List<DialogBody> bodies = new ArrayList<>();
        if (screen.lines() != null && !screen.lines().isEmpty()) {
            Component combined = Component.empty();
            for (int i = 0; i < screen.lines().size(); i++) {
                if (i > 0) combined = combined.append(Component.newline());
                combined = combined.append(Component.text(screen.lines().get(i), NamedTextColor.GRAY));
            }
            bodies.add(DialogBody.plainMessage(combined, 320));
        }

        List<DialogInput> inputs = new ArrayList<>();
        for (FormField field : screen.fields()) {
            if (field instanceof TextField tf) {
                inputs.add(DialogInput.text(tf.key(), Component.text(tf.label(), NamedTextColor.WHITE))
                        .width(240)
                        .initial(tf.initial() == null ? "" : tf.initial())
                        .maxLength(Math.max(1, tf.maxLength()))
                        .build());
            } else if (field instanceof SliderField sf) {
                inputs.add(DialogInput.numberRange(sf.key(), Component.text(sf.label(), NamedTextColor.WHITE),
                                sf.min(), sf.max())
                        .width(240)
                        .step(sf.step())
                        .initial(sf.initial())
                        .build());
            } else if (field instanceof ToggleField bf) {
                inputs.add(DialogInput.bool(bf.key(), Component.text(bf.label(), NamedTextColor.WHITE))
                        .initial(bf.initial())
                        .build());
            } else if (field instanceof DropdownField df) {
                List<SingleOptionDialogInput.OptionEntry> entries = new ArrayList<>();
                for (int i = 0; i < df.ids().size(); i++) {
                    String id = df.ids().get(i);
                    String lbl = i < df.labels().size() ? df.labels().get(i) : id;
                    entries.add(SingleOptionDialogInput.OptionEntry.create(
                            id, Component.text(lbl, NamedTextColor.WHITE), i == df.initialIndex()));
                }
                inputs.add(DialogInput.singleOption(df.key(),
                                Component.text(df.label(), NamedTextColor.WHITE), entries)
                        .width(240)
                        .build());
            }
        }

        ActionButton submitBtn = ActionButton.builder(
                Component.text(screen.submitLabel() == null ? "決定" : screen.submitLabel(),
                        NamedTextColor.GREEN, TextDecoration.BOLD))
                .width(150)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p && screen.onSubmit() != null) {
                        FormValues vals = extractDialogValues(screen.fields(), view);
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (p.isOnline()) screen.onSubmit().accept(p, vals);
                        });
                    }
                }, CALLBACK_OPTIONS))
                .build();

        ActionButton cancelBtn = ActionButton.builder(
                Component.text(screen.cancelLabel() == null ? "キャンセル" : screen.cancelLabel(),
                        NamedTextColor.RED))
                .width(150)
                .action(screen.onCancel() == null ? null : DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (p.isOnline()) screen.onCancel().accept(p);
                        });
                    }
                }, CALLBACK_OPTIONS))
                .build();

        DialogBase base = DialogBase.builder(titleComp)
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .body(bodies)
                .inputs(inputs)
                .build();

        DialogType type = DialogType.confirmation(submitBtn, cancelBtn);
        return Dialog.create(factory -> factory.empty().base(base).type(type));
    }

    private static FormValues extractDialogValues(List<FormField> fields, DialogResponseView view) {
        Map<String, Object> map = new HashMap<>();
        for (FormField f : fields) {
            if (f instanceof TextField tf) {
                String v = view.getText(tf.key());
                map.put(tf.key(), v == null ? tf.initial() : v);
            } else if (f instanceof SliderField sf) {
                Float v = view.getFloat(sf.key());
                map.put(sf.key(), v == null ? sf.initial() : v);
            } else if (f instanceof ToggleField bf) {
                Boolean v = view.getBoolean(bf.key());
                map.put(bf.key(), v == null ? bf.initial() : v);
            } else if (f instanceof DropdownField df) {
                String v = view.getText(df.key());
                String fallback = df.ids().isEmpty() ? "" : df.ids().get(Math.max(0, df.initialIndex()));
                map.put(df.key(), v == null ? fallback : v);
            }
        }
        return new FormValues(map);
    }

    // ------------------------------------------------------------------
    // Bedrock Edition: Floodgate Cumulus Forms (reflective, optional)
    // ------------------------------------------------------------------

    public Object buildBedrockSimpleForm(MenuScreen screen, Player target) throws ReflectiveOperationException {
        Object builder = simpleFormClass.getMethod("builder").invoke(null);
        Class<?> builderClass = builder.getClass();
        builderClass.getMethod("title", String.class).invoke(builder, screen.title());

        StringBuilder content = new StringBuilder();
        if (screen.previewDescription() != null && !screen.previewDescription().isBlank()) {
            content.append(screen.previewDescription()).append("\n");
        }
        if (screen.lines() != null) {
            for (String line : screen.lines()) {
                content.append(line).append("\n");
            }
        }
        builderClass.getMethod("content", String.class).invoke(builder, content.toString().trim());

        Method btnSimple = builderClass.getMethod("button", String.class);
        Method btnWithIcon = builderClass.getMethod("button", String.class, formImageTypeClass, String.class);
        for (MenuButton btn : screen.buttons()) {
            String text = btn.tooltip() != null && !btn.tooltip().isBlank()
                    ? btn.label() + "\n§7" + btn.tooltip()
                    : btn.label();
            if (btn.bedrockIconPath() != null && !btn.bedrockIconPath().isBlank()) {
                btnWithIcon.invoke(builder, text, imageTypePath, btn.bedrockIconPath());
            } else {
                btnSimple.invoke(builder, text);
            }
        }
        boolean hasExit = screen.onExit() != null;
        if (hasExit) {
            btnSimple.invoke(builder, "§c" + (screen.exitLabel() == null ? "戻る" : screen.exitLabel()));
        }

        Consumer<Object> handler = response -> {
            try {
                int idx = (int) response.getClass().getMethod("clickedButtonId").invoke(response);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (target == null || !target.isOnline()) return;
                    if (idx >= 0 && idx < screen.buttons().size()) {
                        Consumer<Player> cb = screen.buttons().get(idx).onClick();
                        if (cb != null) cb.accept(target);
                    } else if (hasExit && idx == screen.buttons().size()) {
                        screen.onExit().accept(target);
                    }
                });
            } catch (Throwable ex) {
                plugin.getLogger().warning("Bedrock フォーム応答の処理に失敗しました: " + ex.getMessage());
            }
        };
        builderClass.getMethod("validResultHandler", Consumer.class).invoke(builder, handler);
        return builderClass.getMethod("build").invoke(builder);
    }

    public Object buildBedrockCustomForm(FormScreen screen, Player target) throws ReflectiveOperationException {
        Object builder = customFormClass.getMethod("builder").invoke(null);
        Class<?> builderClass = builder.getClass();
        builderClass.getMethod("title", String.class).invoke(builder, screen.title());

        boolean hasHeader = screen.lines() != null && !screen.lines().isEmpty();
        if (hasHeader) {
            builderClass.getMethod("label", String.class)
                    .invoke(builder, String.join("\n", screen.lines()));
        }

        Method inputM = builderClass.getMethod("input", String.class, String.class, String.class);
        Method sliderM = builderClass.getMethod("slider", String.class, float.class, float.class, float.class, float.class);
        Method toggleM = builderClass.getMethod("toggle", String.class, boolean.class);
        Method dropdownM = builderClass.getMethod("dropdown", String.class, List.class, int.class);

        for (FormField field : screen.fields()) {
            if (field instanceof TextField tf) {
                inputM.invoke(builder, tf.label(), "", tf.initial() == null ? "" : tf.initial());
            } else if (field instanceof SliderField sf) {
                sliderM.invoke(builder, sf.label(), sf.min(), sf.max(), sf.step(), sf.initial());
            } else if (field instanceof ToggleField bf) {
                toggleM.invoke(builder, bf.label(), bf.initial());
            } else if (field instanceof DropdownField df) {
                dropdownM.invoke(builder, df.label(), df.labels(), Math.max(0, df.initialIndex()));
            }
        }

        Consumer<Object> handler = response -> {
            try {
                Map<String, Object> values = new HashMap<>();
                int offset = hasHeader ? 1 : 0;
                Method asInput = response.getClass().getMethod("asInput", int.class);
                Method asSlider = response.getClass().getMethod("asSlider", int.class);
                Method asToggle = response.getClass().getMethod("asToggle", int.class);
                Method asDropdown = response.getClass().getMethod("asDropdown", int.class);
                for (int i = 0; i < screen.fields().size(); i++) {
                    FormField f = screen.fields().get(i);
                    int idx = offset + i;
                    if (f instanceof TextField tf) {
                        values.put(tf.key(), asInput.invoke(response, idx));
                    } else if (f instanceof SliderField sf) {
                        values.put(sf.key(), asSlider.invoke(response, idx));
                    } else if (f instanceof ToggleField bf) {
                        values.put(bf.key(), asToggle.invoke(response, idx));
                    } else if (f instanceof DropdownField df) {
                        int chosen = (int) asDropdown.invoke(response, idx);
                        String id = (chosen >= 0 && chosen < df.ids().size()) ? df.ids().get(chosen) : "";
                        values.put(df.key(), id);
                    }
                }
                FormValues fv = new FormValues(values);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (target != null && target.isOnline() && screen.onSubmit() != null) {
                        screen.onSubmit().accept(target, fv);
                    }
                });
            } catch (Throwable ex) {
                plugin.getLogger().warning("Bedrock カスタムフォーム応答の処理に失敗しました: " + ex.getMessage());
            }
        };
        builderClass.getMethod("validResultHandler", Consumer.class).invoke(builder, handler);
        if (screen.onCancel() != null) {
            Runnable closed = () -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (target != null && target.isOnline()) screen.onCancel().accept(target);
            });
            builderClass.getMethod("closedResultHandler", Runnable.class).invoke(builder, closed);
        }
        return builderClass.getMethod("build").invoke(builder);
    }

    private boolean sendBedrockMenu(Player player, MenuScreen screen) {
        try {
            Object api = fgGetInstance.invoke(null);
            if (api == null) return false;
            Object form = buildBedrockSimpleForm(screen, player);
            Object res = fgSendForm.invoke(api, player.getUniqueId(), form);
            return res instanceof Boolean b && b;
        } catch (Throwable ex) {
            plugin.getLogger().warning("Bedrock メニュー送信に失敗したためフォールバックします: " + ex.getMessage());
            return false;
        }
    }

    private boolean sendBedrockForm(Player player, FormScreen screen) {
        try {
            Object api = fgGetInstance.invoke(null);
            if (api == null) return false;
            Object form = buildBedrockCustomForm(screen, player);
            Object res = fgSendForm.invoke(api, player.getUniqueId(), form);
            return res instanceof Boolean b && b;
        } catch (Throwable ex) {
            plugin.getLogger().warning("Bedrock フォーム送信に失敗したためフォールバックします: " + ex.getMessage());
            return false;
        }
    }

    public static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    public static String bedrockWeaponIcon(String modelId) {
        return "textures/items/splatoon_" + modelId;
    }
}
