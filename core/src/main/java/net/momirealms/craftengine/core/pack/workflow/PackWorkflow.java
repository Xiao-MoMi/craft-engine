package net.momirealms.craftengine.core.pack.workflow;

public interface PackWorkflow {

    PackWorkflowType<? extends PackWorkflow> type();

    default boolean requiresPackLock() {
        return true;
    }

    default void validate(PackWorkflowValidation validation) {}

    void execute(PackWorkflowContext context) throws Exception;
}
