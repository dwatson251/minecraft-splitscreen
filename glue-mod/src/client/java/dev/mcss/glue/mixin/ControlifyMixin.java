package dev.mcss.glue.mixin;

import dev.isxander.controlify.impl.utils.SetupWizard;
import dev.isxander.controlify.impl.utils.SetupWizardManager;
import dev.mcss.glue.Splitscreen;
import java.util.Optional;
import java.util.function.Consumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Controlify makes any other pad that gives input the current one, and opens a setup wizard for new pads. In
 * splitscreen every client sees every pad, so both would steal other players' controllers.
 */
@Pseudo
@Mixin(targets = "dev.isxander.controlify.impl.controllermanager.ControllerCoordinator", remap = false)
public class ControlifyMixin {
	/** update()'s only Optional.ifPresent is "switch to the first pad giving input". */
	@Redirect(method = "update", at = @At(value = "INVOKE",
			target = "Ljava/util/Optional;ifPresent(Ljava/util/function/Consumer;)V"), require = 1)
	private <T> void mcss$noAutoSwitch(Optional<T> other, Consumer<? super T> switchTo) {
		if (!Splitscreen.ENABLED) other.ifPresent(switchTo);
	}

	@Redirect(method = "onControllerAdded", at = @At(value = "INVOKE",
			target = "Ldev/isxander/controlify/impl/utils/SetupWizardManager;push(Ldev/isxander/controlify/impl/utils/SetupWizard;)V"),
			require = 1)
	private void mcss$noWizard(SetupWizardManager wizards, SetupWizard wizard) {
		if (!Splitscreen.ENABLED) wizards.push(wizard);
	}
}
