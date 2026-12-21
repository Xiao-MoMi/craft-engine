package net.momirealms.craftengine.core.pack.bedrock;

import java.io.IOException;

public final class BedrockInputException extends IOException {
    public BedrockInputException(String message) {
        super(message);
    }

    public BedrockInputException(Exception cause) {
        super(cause.getMessage(), cause);
    }
}
