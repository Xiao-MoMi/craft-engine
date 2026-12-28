int equipment3dPointer(ivec4 value) {
    return value.r * 65536 + value.g * 256 + value.b;
}

ivec2 equipment3dPair(ivec4 value) {
    return ivec2(value.r * 256 + value.g, value.b * 256 + value.a);
}

#ifndef EQUIPMENT3D_NO_ANIMATION
#define EQUIPMENT3D_UNIFORM_DURATION 1
#define EQUIPMENT3D_SEQUENTIAL_FRAMES 2
#define EQUIPMENT3D_INTERPOLATE 4

ivec4 equipment3dAnimationRead(int pixel) {
    int width = textureSize(Sampler0, 0).x;
    int row = pixel / width;
    return ivec4(texelFetch(Sampler0, ivec2(pixel - row * width, row), 0) * 255.0 + 0.5);
}

void equipment3dAnimate(ivec4 header, int face, vec2 uv, ivec2 dimensions, vec2 jitter) {
    int clip = equipment3dPointer(equipment3dAnimationRead(equipment3dPointer(header) + face));
    if (clip == 0) {
        return;
    }
    ivec2 region = equipment3dPair(equipment3dAnimationRead(clip));
    ivec2 firstRow = equipment3dPair(equipment3dAnimationRead(clip + 1));
    ivec2 timing = equipment3dPair(equipment3dAnimationRead(clip + 2));
    ivec4 sequence = equipment3dAnimationRead(clip + 3);
    int flags = sequence.a;
#ifdef EQUIPMENT3D_GLINT_UV
    firstRow.x |= (flags >> 3) << 16;
#endif
    bool sequential = (flags & EQUIPMENT3D_SEQUENTIAL_FRAMES) != 0;
    int steps = clip + 4;
    float time = mod(GameTime * 24000.0, float(timing.x));
    int low = 0;
    int start = 0;
    int next = -1;
    ivec2 current = ivec2(0);
    if ((flags & EQUIPMENT3D_UNIFORM_DURATION) != 0) {
        int duration = timing.x / timing.y;
        low = int(time) / duration;
        start = low * duration;
        current = sequential ? ivec2(low, start + duration)
            : equipment3dPair(equipment3dAnimationRead(steps + low));
    } else {
        // The last rejected step ends at the current start. Keep the upper bound instead of fetching it again.
        int high = timing.y;
        while (low < high) {
            int middle = (low + high) / 2;
            ivec2 candidate = equipment3dPair(equipment3dAnimationRead(steps + middle));
            if (time < float(candidate.y)) {
                next = high == middle + 1 && high < timing.y ? current.x : -1;
                high = middle;
                current = candidate;
            } else {
                low = middle + 1;
                start = candidate.y;
            }
        }
    }
    // Color frames are consecutive. Only masks need a lookup for shared rows and the original glint position.
    ivec2 currentOrigin = firstRow + current.x * region.x;
    vec2 atlasSize = vec2(textureSize(Sampler0, 0));
    vec2 localUv = uv * vec2(dimensions) - vec2(0, region.y);
    texCoord = (vec2(0, currentOrigin.y) + localUv) / atlasSize + jitter;
#ifndef EQUIPMENT3D_NO_MASKS
    int masks = equipment3dPointer(sequence);
    if (masks != 0) {
        ivec2 entry = equipment3dPair(equipment3dAnimationRead(masks + current.x));
        currentOrigin.x = firstRow.x + entry.x;
        equipment3dAnimationMasks.x = entry.y == 0 ? -2.0 : float(entry.y - currentOrigin.y) / atlasSize.y;
    }
#endif
#ifdef EQUIPMENT3D_GLINT_UV
    texCoordGlint = (vec2(0, currentOrigin.x) + localUv) / equipment3dGlintSize + equipment3dGlintJitter;
#endif
    if ((flags & EQUIPMENT3D_INTERPOLATE) == 0) {
        return;
    }
    equipment3dFrameBlend = (time - float(start)) / float(current.y - start);
    if (equipment3dFrameBlend <= 0.0) {
        return;
    }
    int nextStep = low + 1 == timing.y ? 0 : low + 1;
    if (sequential) {
        next = nextStep;
    } else if (next < 0) {
        next = timing.y == 1 ? current.x : equipment3dPair(equipment3dAnimationRead(steps + nextStep)).x;
    }
    if (next == current.x) {
        equipment3dNextTexCoord = texCoord;
#ifndef EQUIPMENT3D_NO_MASKS
        equipment3dAnimationMasks.y = equipment3dAnimationMasks.x;
#endif
        return;
    }
    int nextRow = firstRow.y + next * region.x;
    equipment3dNextTexCoord = (vec2(0, nextRow) + localUv) / atlasSize + jitter;
#ifndef EQUIPMENT3D_NO_MASKS
    if (masks != 0) {
        int row = equipment3dPair(equipment3dAnimationRead(masks + next)).y;
        equipment3dAnimationMasks.y = row == 0 ? -2.0 : float(row - nextRow) / atlasSize.y;
    }
#endif
}
#endif
