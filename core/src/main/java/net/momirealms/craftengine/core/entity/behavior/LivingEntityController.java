package net.momirealms.craftengine.core.entity.behavior;

public abstract class LivingEntityController extends EntityController {

    public boolean handleTravel() {
        return false;
    }

    public static boolean dispatchTravel(EntityController controller) {
        return controller instanceof LivingEntityController living && living.handleTravel();
    }
}
