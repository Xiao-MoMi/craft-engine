package net.momirealms.craftengine.core.entity.behavior;

import net.momirealms.craftengine.core.entity.Mob;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public abstract class EntityController {
    public static final EntityController EMPTY_CONTROLLER = new EmptyController();

    @Nullable
    public EntityTicker createTicker() {
        return null;
    }

    @Nullable
    public <T extends EntityController> T get(Class<T> type, int index) {
        return index == 0 && type.isInstance(this) ? type.cast(this) : null;
    }

    public static EntityController createController(Mob owner, List<EntityBehaviorTemplate> templates) {
        return switch (templates.size()) {
            case 0 -> EMPTY_CONTROLLER;
            case 1 -> templates.getFirst().createController(owner);
            case 2 -> new DualController(templates.getFirst().createController(owner), templates.getLast().createController(owner));
            default -> {
                EntityController[] controllers = new EntityController[templates.size()];
                for (int i = 0; i < controllers.length; i++) {
                    controllers[i] = templates.get(i).createController(owner);
                }
                yield new CompositeController(controllers);
            }
        };
    }

    @Nullable
    private static EntityTicker combineTickers(@Nullable EntityTicker first, @Nullable EntityTicker second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        return new DualTicker(first, second);
    }

    private static final class DualTicker implements EntityTicker {
        private final EntityTicker first;
        private final EntityTicker second;

        private DualTicker(EntityTicker first, EntityTicker second) {
            this.first = first;
            this.second = second;
        }

        @Override
        public void tick() {
            this.first.tick();
            this.second.tick();
        }
    }

    private static final class CompositeTicker implements EntityTicker {
        private final EntityTicker[] tickers;

        private CompositeTicker(EntityTicker[] tickers) {
            this.tickers = tickers;
        }

        @Override
        public void tick() {
            for (EntityTicker ticker : this.tickers) {
                ticker.tick();
            }
        }
    }

    private static final class EmptyController extends EntityController {

        @Override
        @Nullable
        public <T extends EntityController> T get(Class<T> type, int index) {
            return null;
        }
    }

    private static final class DualController extends EntityController {
        private final EntityController first;
        private final EntityController second;

        private DualController(EntityController first, EntityController second) {
            this.first = first;
            this.second = second;
        }

        @Override
        @Nullable
        public EntityTicker createTicker() {
            return combineTickers(this.first.createTicker(), this.second.createTicker());
        }

        @Override
        @SuppressWarnings("unchecked")
        @Nullable
        public <C extends EntityController> C get(Class<C> clazz, int index) {
            if (index == 0) {
                return clazz.isInstance(this.first) ? (C) this.first : null;
            }
            if (index == 1) {
                return clazz.isInstance(this.second) ? (C) this.second : null;
            }
            return null;
        }
    }

    private static final class CompositeController extends EntityController {
        private final EntityController[] controllers;

        private CompositeController(EntityController[] controllers) {
            this.controllers = controllers;
        }

        @Override
        @Nullable
        public EntityTicker createTicker() {
            EntityTicker first = null;
            EntityTicker second = null;
            List<EntityTicker> tickers = null;
            for (EntityController controller : this.controllers) {
                EntityTicker ticker = controller.createTicker();
                if (ticker == null) {
                    continue;
                }
                if (first == null) {
                    first = ticker;
                } else if (second == null) {
                    second = ticker;
                } else {
                    if (tickers == null) {
                        tickers = new ArrayList<>(this.controllers.length);
                        tickers.add(first);
                        tickers.add(second);
                    }
                    tickers.add(ticker);
                }
            }
            if (tickers == null) {
                return combineTickers(first, second);
            }
            return new CompositeTicker(tickers.toArray(EntityTicker[]::new));
        }

        @Override
        @SuppressWarnings("unchecked")
        @Nullable
        public <C extends EntityController> C get(Class<C> clazz, int index) {
            if (index >= 0 && index < this.controllers.length) {
                EntityController controller = this.controllers[index];
                if (clazz.isInstance(controller)) {
                    return (C) controller;
                }
            }
            return null;
        }
    }
}
