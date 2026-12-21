package net.momirealms.craftengine.core.pack.workflow.impl;

import net.momirealms.craftengine.core.pack.workflow.*;

import java.io.IOException;

public record PublishGeyserHeadsWorkflow(String output) implements PackWorkflow {
    public static final PackWorkflowFactory<PublishGeyserHeadsWorkflow> FACTORY = section -> new PublishGeyserHeadsWorkflow(section.getNonEmptyString("output"));

    @Override
    public PackWorkflowType<PublishGeyserHeadsWorkflow> type() {
        return PackWorkflows.PUBLISH_GEYSER_HEADS;
    }

    @Override
    public boolean requiresPackLock() {
        return false;
    }

    @Override
    public void validate(PackWorkflowValidation validation) {
        validation.publishGeyserHeads(this.output);
    }

    @Override
    public void execute(PackWorkflowContext context) throws IOException {
        context.publishGeyserHeads(this.output);
    }
}
