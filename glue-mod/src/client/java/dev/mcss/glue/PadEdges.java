package dev.mcss.glue;

import dev.isxander.controlify.api.utils.event.EventSource;
import dev.isxander.controlify.impl.Controlify;
import dev.isxander.controlify.impl.controller.ControllerImpl;
import dev.isxander.controlify.impl.input.mapping.GamepadInputs;
import dev.isxander.controlify.impl.input.signal.PhysicalInputSignal;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.Identifier;

/**
 * Button presses and releases of every connected pad, polled once per client tick. Controlify keeps polling pads
 * that aren't its current controller, so this sees all of them. Pad identities (ControllerImpl, uid) are only
 * meaningful inside this process: the same physical pad can get a different uid and GUID in another client.
 */
final class PadEdges {
	record Edge(ControllerImpl pad, String button, boolean down, long time) {}

	static final List<Identifier> BUTTONS = List.of(GamepadInputs.SOUTH_BUTTON, GamepadInputs.EAST_BUTTON,
			GamepadInputs.WEST_BUTTON, GamepadInputs.NORTH_BUTTON, GamepadInputs.LEFT_SHOULDER_BUTTON,
			GamepadInputs.RIGHT_SHOULDER_BUTTON, GamepadInputs.LEFT_STICK_BUTTON, GamepadInputs.RIGHT_STICK_BUTTON,
			GamepadInputs.BACK_BUTTON, GamepadInputs.START_BUTTON, GamepadInputs.DPAD_UP_BUTTON,
			GamepadInputs.DPAD_DOWN_BUTTON, GamepadInputs.DPAD_LEFT_BUTTON, GamepadInputs.DPAD_RIGHT_BUTTON);
	static final String START = GamepadInputs.START_BUTTON.getPath();

	/** Buttons held per pad, kept up to date by the pad's input pipeline (every connected pad, not just the current one). */
	private static final Map<ControllerImpl, Set<String>> HELD = new IdentityHashMap<>();
	private static final Map<ControllerImpl, EventSource.Subscription> SUBSCRIPTIONS = new IdentityHashMap<>();
	private static final List<Edge> QUEUE = new ArrayList<>();
	private List<ControllerImpl> pads = List.of();
	private int lastCount = -1;

	/**
	 * Steam Input's virtual pad (Valve 28de:11ff) mirrors a real one, so seeing both would make one press count
	 * twice. AppRun already hides it from SDL; this is the fallback if a Steam client still lets it through.
	 */
	private static boolean steamVirtual(ControllerImpl pad) {
		var hid = pad.info().hid();
		return hid != null && hid.vendorId() == 0x28de && hid.productId() == 0x11ff;
	}

	/** Connected pads; empty before Controlify has discovered controllers. */
	List<ControllerImpl> pads() {
		return pads;
	}

	/** This tick's edges, or null while Controlify isn't ready. */
	List<Edge> poll() {
		Controlify c = Controlify.instance();
		if (c.getControllerManager().isEmpty()) return null;
		// out-of-focus input: only one tile has focus. Mixed input: Steam turns Deck controls into keyboard/mouse
		// events as well, and switching input mode on every press made Controlify reset menu focus
		var global = c.config().getSettings().globalSettings();
		if (!global.outOfFocusInput || !global.mixedInput) {
			global.outOfFocusInput = true;
			global.mixedInput = true;
			c.config().markDirty();
		}
		var all = c.getControllerManager().get().getAllControllers();
		pads = all.stream().filter(p -> !steamVirtual(p)).toList();
		if (all.size() != lastCount) {
			lastCount = all.size();
			SplitscreenGlue.LOG.info("[mcss] controllers: {}", all.stream()
					.map(p -> p.name() + (steamVirtual(p) ? " (Steam virtual, ignored)" : "") + " uid=" + p.uid() + " "
							+ (p.info().hid() == null ? "no hid" : p.info().hid().toString()))
					.toList());
		}
		SUBSCRIPTIONS.entrySet().removeIf(e -> {
			if (pads.contains(e.getKey())) return false;
			e.getValue().close();
			HELD.remove(e.getKey());
			return true;
		});
		for (ControllerImpl pad : pads) SUBSCRIPTIONS.computeIfAbsent(pad, PadEdges::listen);
		List<Edge> out = new ArrayList<>(QUEUE);
		QUEUE.clear();
		out.removeIf(e -> !pads.contains(e.pad()));
		return out;
	}

	private static EventSource.Subscription listen(ControllerImpl pad) {
		return pad.input().inputPipeline().sourceProcessedPhysicalSignals().subscribe(signal -> {
			if (!(signal instanceof PhysicalInputSignal.ButtonChanged b) || !BUTTONS.contains(b.input())) return;
			Set<String> held = HELD.computeIfAbsent(pad, p -> new java.util.HashSet<>());
			String button = b.input().getPath();
			if (b.state() ? held.add(button) : held.remove(button)) {
				QUEUE.add(new Edge(pad, button, b.state(), System.currentTimeMillis()));
			}
		});
	}

	/** X and Y (west, north) on this view's own pad, as bits 1 and 2; 0 without one. */
	static int currentFaceButtons() {
		ControllerImpl pad = Controlify.instance().getCurrentController().orElse(null);
		Set<String> held = pad == null ? null : HELD.get(pad);
		if (held == null) return 0;
		return (held.contains(GamepadInputs.WEST_BUTTON.getPath()) ? 1 : 0)
				| (held.contains(GamepadInputs.NORTH_BUTTON.getPath()) ? 2 : 0);
	}
}
