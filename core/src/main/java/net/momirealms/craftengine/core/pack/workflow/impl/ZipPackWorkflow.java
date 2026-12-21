package net.momirealms.craftengine.core.pack.workflow.impl;

import net.momirealms.craftengine.core.pack.workflow.*;

public record ZipPackWorkflow(String path, boolean protection, boolean storePng, boolean storeOgg) implements PackWorkflow {
    public static final PackWorkflowFactory<ZipPackWorkflow> FACTORY = section -> new ZipPackWorkflow(
            section.getNonEmptyString("path"), section.getBoolean("protection", false),
            section.getBoolean("store-png", false), section.getBoolean("store-ogg", false));

    public ZipPackWorkflow(String path, boolean protection, boolean storePng) {
        this(path, protection, storePng, false);
    }

    public ZipPackWorkflow(String path, boolean protection) {
        this(path, protection, false);
    }

    @Override
    public PackWorkflowType<ZipPackWorkflow> type() {
        return PackWorkflows.ZIP;
    }

    @Override
    public void validate(PackWorkflowValidation validation) {
        validation.zip(this.path, this.protection);
    }

    @Override
    public void execute(PackWorkflowContext context) throws Exception {
        context.zip(this.path, this.protection, this.storePng, this.storeOgg);
    }
}
