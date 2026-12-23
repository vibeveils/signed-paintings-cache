package com.signedpaintingscache.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.tabs.GridLayoutTab;
import net.minecraft.client.gui.components.tabs.MenuTabBar;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * Settings screen made only of vanilla widgets: the tab bar from Create World, and two columns of options per tab.
 * One page shows a plain title instead of tabs. Pages don't scroll, so keep each to about six rows (240 GUI pixels
 * is the smallest screen Minecraft allows), and keep labels under {@link #WIDTH} so their text doesn't scroll either.
 *
 * <p>Changes go straight into the config object; {@link #save()} runs when the screen closes.
 */
public abstract class OptionsMenu<C> extends Screen {
	protected static final int WIDTH = 150;
	private static final int GAP = 10;
	protected static final int FULL_WIDTH = WIDTH * 2 + GAP;

	protected final @Nullable Screen parent;
	protected final C config;
	private final C defaults;
	private final TabManager tabManager = new TabManager(w -> this.addRenderableWidget(w), this::removeWidget);
	private final List<Page> pages = new ArrayList<>();
	private HeaderAndFooterLayout layout;
	private @Nullable MenuTabBar tabBar;
	private int openPage;

	protected OptionsMenu(@Nullable Screen parent, Component title, C config, C defaults) {
		super(title);
		this.parent = parent;
		this.config = config;
		this.defaults = defaults;
	}

	/** Add pages with {@link #page}. Runs again whenever the screen is rebuilt. */
	protected abstract void addPages();

	protected abstract void save();

	/** Runs after any option changed, before the other widgets are refreshed. */
	protected void changed() {
	}

	/** Runs after the open page was put back to its defaults. */
	protected void afterReset() {
	}

	/** Which page to show first (0 = leftmost). */
	public OptionsMenu<C> openAt(int page) {
		this.openPage = page;
		return this;
	}

	protected Page page(Component title) {
		Page page = new Page(title);
		this.pages.add(page);
		return page;
	}

	@Override
	protected void init() {
		if (!this.pages.isEmpty()) {
			this.openPage = Math.max(0, this.pages.indexOf(this.tabManager.getCurrentTab()));
			this.pages.clear();
		}

		this.addPages();
		this.openPage = Math.min(this.openPage, this.pages.size() - 1);
		this.layout = new HeaderAndFooterLayout(this);
		this.tabBar = null;
		if (this.pages.size() > 1) {
			MenuTabBar.Builder builder = MenuTabBar.builder(this.tabManager, this.width);
			for (Page page : this.pages) {
				builder.addTab(page.title, page);
			}
			this.tabBar = builder.build();
			this.addRenderableWidget(this.tabBar);
		} else {
			this.layout.addTitleHeader(this.title, this.font);
		}

		LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(GAP));
		Button reset = footer.addChild(Button.builder(Component.translatable("controls.reset"), b -> this.resetPage()).width(WIDTH).build());
		reset.setTooltip(Tooltip.create(Component.literal(this.pages.size() > 1
				? "Put the options on this tab back to their defaults" : "Put these options back to their defaults")));
		footer.addChild(Button.builder(CommonComponents.GUI_DONE, b -> this.onClose()).width(WIDTH).build());
		this.layout.visitWidgets(widget -> {
			widget.setTabOrderGroup(1);
			this.addRenderableWidget(widget);
		});

		if (this.tabBar != null) {
			this.tabBar.selectTab(this.openPage, false);
		} else {
			this.tabManager.setCurrentTab(this.pages.getFirst(), false);
		}
		this.repositionElements();
		this.refresh(null);
	}

	@Override
	protected void repositionElements() {
		int top = this.layout.getHeaderHeight();
		if (this.tabBar != null) {
			this.tabBar.arrangeElements(this.width);
			top = this.tabBar.getRectangle().bottom();
			this.layout.setHeaderHeight(top);
		}
		this.tabManager.setTabArea(new ScreenRectangle(0, top, this.width, this.height - this.layout.getFooterHeight() - top));
		this.layout.arrangeElements();
	}

	/** Shows the config's current values, except on the widget being used right now. */
	private void refresh(@Nullable AbstractWidget source) {
		for (Page page : this.pages) {
			for (Option option : page.options) {
				if (option.widget != source) option.show.run();
				option.widget.active = option.condition == null || option.condition.getAsBoolean();
			}
		}
	}

	private void changedBy(AbstractWidget source) {
		this.changed();
		this.refresh(source);
	}

	private void resetPage() {
		if (this.tabManager.getCurrentTab() instanceof OptionsMenu<?>.Page page) {
			page.options.forEach(option -> option.reset.run());
			this.changed();
			this.afterReset();
			this.rebuildWidgets();
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// Ctrl+Tab and Ctrl+1-9 switch tabs, as on vanilla's tabbed screens.
		return this.tabBar != null && this.tabBar.keyPressed(event) || super.keyPressed(event);
	}

	@Override
	protected void extractMenuBackground(GuiGraphicsExtractor graphics) {
		if (this.tabBar == null || this.minecraft.level != null) {
			super.extractMenuBackground(graphics);
			return;
		}
		int top = this.layout.getHeaderHeight();
		graphics.blit(GuiPipeline.TEXTURED, CreateWorldScreen.TAB_HEADER_BACKGROUND, 0, 0, 0F, 0F, this.width, top, 16, 16);
		this.extractMenuBackground(graphics, 0, top, this.width, this.height);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		super.extractRenderState(graphics);
		if (this.tabBar != null) {
			graphics.blit(GuiPipeline.TEXTURED, Screen.FOOTER_SEPARATOR,
					0, this.height - this.layout.getFooterHeight() - 2, 0F, 0F, this.width, 2, 32, 2);
		}
	}

	@Override
	public void removed() {
		this.save();
		super.removed();
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.parent);
	}

	/** Whole numbers from {@code min} to {@code max}. */
	protected static List<Integer> range(int min, int max, int step) {
		List<Integer> values = new ArrayList<>();
		for (int v = min; v <= max; v += step) {
			values.add(v);
		}
		return values;
	}

	private record Option(AbstractWidget widget, Runnable show, Runnable reset, @Nullable BooleanSupplier condition) {
	}

	/** One entry of {@link Page#checkboxes}. */
	protected record Check(Component name, BooleanSupplier get, java.util.function.Consumer<Boolean> set) {
	}

	/** One tab. Options fill two columns, left to right; {@link #full} and {@link #needs} affect only the next one. */
	protected final class Page extends GridLayoutTab {
		private final Component title;
		private final List<Option> options = new ArrayList<>();
		private final GridLayout.RowHelper rows;
		private boolean nextFull;
		private @Nullable BooleanSupplier nextCondition;
		private boolean empty = true;

		private Page(Component title) {
			this.title = title;
			this.layout.columnSpacing(GAP).rowSpacing(4);
			this.rows = this.layout.createRowHelper(2);
		}

		/** Makes the next option span both columns. */
		public Page full() {
			this.nextFull = true;
			return this;
		}

		/** Greys out the next option while {@code condition} is false. */
		public Page needs(BooleanSupplier condition) {
			this.nextCondition = condition;
			return this;
		}

		public Page section(Component heading) {
			StringWidget widget = new StringWidget(heading.copy().withStyle(net.minecraft.ChatFormatting.YELLOW), OptionsMenu.this.font);
			this.rows.addChild(widget, 2, this.layout.newCellSettings().paddingTop(this.empty ? 0 : 3));
			this.empty = false;
			return this;
		}

		public Page text(Component text) {
			MultiLineTextWidget widget = new MultiLineTextWidget(text.copy().withStyle(net.minecraft.ChatFormatting.GRAY), OptionsMenu.this.font);
			this.addWide(widget.setMaxWidth(FULL_WIDTH));
			return this;
		}

		public Page button(Component name, Component tooltip, Button.OnPress action) {
			Button button = Button.builder(name, action).width(this.nextWidth()).tooltip(Tooltip.create(tooltip)).build();
			this.add(button, () -> { }, () -> { });
			return this;
		}

		public Page toggle(Component name, Component tooltip, Function<C, Boolean> get, BiConsumer<C, Boolean> set) {
			return this.choice(name, tooltip, List.of(true, false), v -> v ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF, get, set);
		}

		/** A button that cycles through a few values. Shift-click goes backwards. */
		public <T> Page choice(Component name, Component tooltip, List<T> values, Function<T, Component> label,
				Function<C, T> get, BiConsumer<C, T> set) {
			Tooltip tip = Tooltip.create(tooltip);
			CycleButton<T> button = CycleButton.builder(label, get.apply(config)).withValues(values).withTooltip(v -> tip)
					.create(0, 0, this.nextWidth(), 20, name, (b, v) -> {
						set.accept(config, v);
						OptionsMenu.this.changedBy(b);
					});
			this.add(button, () -> button.setValue(get.apply(config)), () -> set.accept(config, get.apply(defaults)));
			return this;
		}

		/** A slider that stops at each of {@code values}, which must be in ascending order. */
		public <N extends Number> Page slider(Component name, Component tooltip, List<N> values, Function<N, Component> label,
				Function<C, N> get, BiConsumer<C, N> set) {
			StepSlider<N> slider = new StepSlider<>(this.nextWidth(), values,
					v -> CommonComponents.optionNameValue(name, label.apply(v)), get.apply(config));
			slider.onChange = v -> {
				set.accept(config, v);
				OptionsMenu.this.changedBy(slider);
			};
			slider.setTooltip(Tooltip.create(tooltip));
			this.add(slider, () -> slider.show(get.apply(config)), () -> set.accept(config, get.apply(defaults)));
			return this;
		}

		/** Three columns of checkboxes with "all" and "none" buttons above. Reset ticks everything. */
		public Page checkboxes(Component all, Component none, List<Check> checks) {
			Button allButton = Button.builder(all, b -> this.setAll(checks, true)).width(WIDTH).build();
			this.rows.addChild(allButton);
			this.rows.addChild(Button.builder(none, b -> this.setAll(checks, false)).width(WIDTH).build());
			this.options.add(new Option(allButton, () -> { }, () -> checks.forEach(c -> c.set.accept(true)), null));

			int columnWidth = (FULL_WIDTH - 2 * 5) / 3;
			GridLayout grid = new GridLayout().columnSpacing(5).rowSpacing(4);
			GridLayout.RowHelper helper = grid.createRowHelper(3);
			for (Check check : checks) {
				Checkbox box = Checkbox.builder(check.name, OptionsMenu.this.font).selected(check.get.getAsBoolean())
						.maxWidth(columnWidth).onValueChange((b, on) -> check.set.accept(on)).build();
				helper.addChild(box);
			}
			for (int column = 0; column < 3; column++) {
				grid.addChild(new net.minecraft.client.gui.layouts.SpacerElement(columnWidth, 0), checks.size() / 3 + 1, column);
			}
			this.addWide(grid);
			return this;
		}

		private void setAll(List<Check> checks, boolean on) {
			checks.forEach(c -> c.set.accept(on));
			OptionsMenu.this.rebuildWidgets();
		}

		private void addWide(LayoutElement element) {
			this.rows.addChild(element, 2, this.layout.newCellSettings().paddingTop(this.empty ? 0 : 2));
			this.empty = false;
		}

		private int nextWidth() {
			return this.nextFull ? FULL_WIDTH : WIDTH;
		}

		private void add(AbstractWidget widget, Runnable show, Runnable reset) {
			this.rows.addChild(widget, this.nextFull ? 2 : 1);
			this.options.add(new Option(widget, show, reset, this.nextCondition));
			this.nextFull = false;
			this.nextCondition = null;
			this.empty = false;
		}
	}

	private static final class StepSlider<N extends Number> extends AbstractSliderButton {
		private final List<N> values;
		private final Function<N, Component> label;
		private java.util.function.Consumer<N> onChange = v -> { };
		private int index;

		private StepSlider(int width, List<N> values, Function<N, Component> label, N current) {
			super(0, 0, width, 20, Component.empty(), 0);
			this.values = values;
			this.label = label;
			this.show(current);
		}

		/** Shows a value as it is, even one typed into the config file that lies between two steps. */
		private void show(N current) {
			this.index = 0;
			for (int i = 1; i < this.values.size(); i++) {
				if (Math.abs(this.values.get(i).doubleValue() - current.doubleValue())
						< Math.abs(this.values.get(this.index).doubleValue() - current.doubleValue())) {
					this.index = i;
				}
			}
			this.value = (double) this.index / (this.values.size() - 1);
			this.setMessage(this.label.apply(current));
		}

		private void moveTo(int newIndex) {
			newIndex = Math.clamp(newIndex, 0, this.values.size() - 1);
			this.value = (double) newIndex / (this.values.size() - 1);
			if (newIndex != this.index) {
				this.index = newIndex;
				this.setMessage(this.label.apply(this.values.get(newIndex)));
				this.onChange.accept(this.values.get(newIndex));
			}
		}

		@Override
		protected void setValue(double newValue) {
			this.moveTo((int) Math.round(newValue * (this.values.size() - 1)));
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			if (this.canChangeValue && (event.isLeft() || event.isRight())) {
				this.moveTo(this.index + (event.isLeft() ? -1 : 1));
				return true;
			}
			return super.keyPressed(event);
		}

		@Override
		protected void updateMessage() {
		}

		@Override
		protected void applyValue() {
		}
	}
}
