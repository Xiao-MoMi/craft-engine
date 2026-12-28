#define EQUIPMENT3D_TEXEL_CHANNEL_SCALE 255.0
#define EQUIPMENT3D_TEXEL_ROUNDING_BIAS 0.5
#define EQUIPMENT3D_BYTE_BASE 256
#define EQUIPMENT3D_POSITION_SCALE 4096.0
#define EQUIPMENT3D_POSITION_BIAS 128.0
#define EQUIPMENT3D_UV_NORMALIZATION 65535.0
#define EQUIPMENT3D_LAYER_WOLF_BODY 1
#define EQUIPMENT3D_LAYER_HORSE_BODY 2
#define EQUIPMENT3D_LAYER_LLAMA_BODY 3
#define EQUIPMENT3D_LAYER_HUMANOID 4
#define EQUIPMENT3D_LAYER_HUMANOID_LEGGINGS 5
#define EQUIPMENT3D_LAYER_WINGS 6
#define EQUIPMENT3D_LAYER_PIG_SADDLE 7
#define EQUIPMENT3D_LAYER_STRIDER_SADDLE 8
#define EQUIPMENT3D_LAYER_CAMEL_SADDLE 9
#define EQUIPMENT3D_LAYER_HORSE_SADDLE 10
#define EQUIPMENT3D_LAYER_DONKEY_SADDLE 11
#define EQUIPMENT3D_LAYER_MULE_SADDLE 12
#define EQUIPMENT3D_LAYER_SKELETON_HORSE_SADDLE 13
#define EQUIPMENT3D_LAYER_ZOMBIE_HORSE_SADDLE 14
#define EQUIPMENT3D_LAYER_HAPPY_GHAST_BODY 15
#define EQUIPMENT3D_LAYER_NAUTILUS_BODY 16
#define EQUIPMENT3D_LAYER_NAUTILUS_SADDLE 17
#define EQUIPMENT3D_LAYER_CAMEL_HUSK_SADDLE 18
#define EQUIPMENT3D_LAYER_HUMANOID_BABY 19

mat3 equipment3dVerticalBasis(vec3 basisX, vec3 basisY, vec3 basisNormal, bool upperFace, bool flipXY) {
    vec3 verticalY = flipXY ? -basisNormal : basisNormal;
    vec3 verticalZ = flipXY ? -basisY : basisY;
    return upperFace ? mat3(-basisX, -verticalY, -verticalZ) : mat3(-basisX, verticalY, verticalZ);
}

vec3 equipment3dVerticalAnchor(vec3 corner1, vec3 corner2, vec3 basisNormal, float height, bool upperFace, bool flipXY) {
    return upperFace == flipXY ? corner2 - height * basisNormal : corner1;
}

#ifdef EQUIPMENT3D_SUBGROUP_SUPPORTED
#ifdef VULKAN
#define EQUIPMENT3D_VERTEX_ID gl_VertexIndex
#define EQUIPMENT3D_INSTANCE_ID gl_InstanceIndex
#else
#define EQUIPMENT3D_VERTEX_ID gl_VertexID
#define EQUIPMENT3D_INSTANCE_ID gl_InstanceID
#endif

struct Equipment3dFace {
    uint lanes[4];
    vec3 corners[4];
    vec2 uvs[4];
    bool complete;
    bool valid;
};

vec4 equipment3dCarrierUvBox(int layerType, int part, vec2 uvMin) {
    if (layerType == EQUIPMENT3D_LAYER_HUMANOID || layerType == EQUIPMENT3D_LAYER_HUMANOID_LEGGINGS) {
        return vec4(part == 0 ? 16.0 : part == 2 || part == 3 ? 40.0 : 0.0,
            part == 1 ? 0.0 : 16.0, part == 0 || part == 1 ? 8.0 : 4.0, part == 1 ? 8.0 : 4.0);
    }
    if (layerType == EQUIPMENT3D_LAYER_WINGS) return vec4(22.0, 0.0, 10.0, 2.0);
    if (layerType == EQUIPMENT3D_LAYER_WOLF_BODY) {
        if (part == 0) return vec4(18.0, 14.0, 6.0, 6.0);
        if (part == 1) return vec4(0.0, 0.0, 6.0, 4.0);
        if (part == 2) return vec4(21.0, 0.0, 8.0, 7.0);
        return vec4(part == 3 ? 9.0 : 0.0, 18.0, 2.0, 2.0);
    }
    if (layerType == EQUIPMENT3D_LAYER_HORSE_BODY
        || (layerType >= EQUIPMENT3D_LAYER_HORSE_SADDLE && layerType <= EQUIPMENT3D_LAYER_ZOMBIE_HORSE_SADDLE)) {
        if (part == 7 || part == 8) return vec4(32.0, 2.0, 0.0, 16.0);
        if (part == 0) return vec4(0.0, 32.0, 10.0, 22.0);
        if (part == 1) return vec4(0.0, 35.0, 4.0, 7.0);
        if (part == 2) return vec4(42.0, 36.0, 3.0, 4.0);
        return vec4(48.0, 21.0, 4.0, 4.0);
    }
    if (layerType == EQUIPMENT3D_LAYER_LLAMA_BODY) {
        if (part == 0) return vec4(29.0, 0.0, 12.0, 10.0);
        if (part == 1) return vec4(0.0, 0.0, 4.0, 9.0);
        if (part == 2) return vec4(29.0, 29.0, 4.0, 4.0);
        if (part == 3) return vec4(29.0, 29.0, 4.0, 4.0);
        if (part == 4) return vec4(29.0, 29.0, 4.0, 4.0);
        if (part == 5) return vec4(29.0, 29.0, 4.0, 4.0);
        if (part == 6) return vec4(45.0, 28.0, 8.0, 3.0);
        if (part == 7) return vec4(45.0, 41.0, 8.0, 3.0);
    }
    if (layerType == EQUIPMENT3D_LAYER_PIG_SADDLE) {
        if (part == 0) return vec4(28.0, 8.0, 10.0, 8.0);
        if (part == 1) return vec4(0.0, 0.0, 8.0, 8.0);
        if (part == 2) return vec4(0.0, 16.0, 4.0, 4.0);
        if (part == 3) return vec4(0.0, 16.0, 4.0, 4.0);
        if (part == 4) return vec4(0.0, 16.0, 4.0, 4.0);
        if (part == 5) return vec4(0.0, 16.0, 4.0, 4.0);
    }
    if (layerType == EQUIPMENT3D_LAYER_STRIDER_SADDLE) {
        if (part == 0) return vec4(0.0, 0.0, 16.0, 16.0);
        if (part == 1) return vec4(0.0, 32.0, 4.0, 4.0);
        if (part == 2) return vec4(0.0, 55.0, 4.0, 4.0);
    }
    if (layerType == EQUIPMENT3D_LAYER_CAMEL_SADDLE || layerType == EQUIPMENT3D_LAYER_CAMEL_HUSK_SADDLE) {
        if (part == 0) return vec4(0.0, 25.0, 15.0, 27.0);
        if (part == 1) return vec4(60.0, 24.0, 7.0, 19.0);
        if (part == 2) return vec4(122.0, 0.0, 3.0, 0.0);
        if (part == 3) return vec4(0.0, 26.0, 5.0, 5.0);
        if (part == 4) return vec4(0.0, 0.0, 5.0, 5.0);
        if (part == 5) return vec4(94.0, 16.0, 5.0, 5.0);
        if (part == 6) return vec4(58.0, 16.0, 5.0, 5.0);
        if (part == 7) return vec4(67.0, 0.0, 3.0, 2.0);
        if (part == 8) return vec4(45.0, 0.0, 3.0, 2.0);
        if (part == 9) return vec4(84.0, 57.0, 7.0, 0.0);
    }
    if (layerType == EQUIPMENT3D_LAYER_HAPPY_GHAST_BODY) {
        return part == 0 ? vec4(0.0, 0.0, 16.0, 16.0) : vec4(0.0, 32.0, 16.0, 5.0);
    }
    if (layerType == EQUIPMENT3D_LAYER_NAUTILUS_BODY || layerType == EQUIPMENT3D_LAYER_NAUTILUS_SADDLE) {
        if (part == 0) return vec4(0.0, 54.0, 10.0, 14.0);
        if (part == 1) return vec4(54.0, 62.0, 10.0, 4.0);
        if (part == 2) return vec4(54.0, 54.0, 10.0, 4.0);
        if (part == 3) return vec4(54.0, 70.0, 6.0, 4.0);
        return vec4(0.0, 0.0, 14.0, 16.0);
    }
    if (layerType == EQUIPMENT3D_LAYER_HUMANOID_BABY) {
        if (part == 0) return uvMin.y >= 32.0 ? vec4(0.0, 36.0, 5.9, 2.9) : vec4(0.0, 17.0, 6.0, 3.0);
        if (part == 1) return vec4(0.0, 0.0, 9.0, 8.0);
        if (part == 2) return vec4(30.0, 25.0, 2.0, 3.0);
        if (part == 3) return vec4(30.0, 17.0, 2.0, 3.0);
        if (part == 4) return vec4(18.0, 17.0, 3.0, 3.0);
        if (part == 5) return vec4(18.0, 24.0, 3.0, 3.0);
        return vec4(0.0, part == 6 ? 25.0 : 29.0, 3.0, 3.0);
    }
    return vec4(0.0);
}

int equipment3dBoxFaceIndex(vec2 uvMin, vec4 uvBox) {
    float width = uvBox.z;
    float depth = uvBox.w;
    float u = uvMin.x - uvBox.x;
    if (uvMin.y - uvBox.y < depth * 0.5) {
        return u < depth + width * 0.5 ? 0 : 1;
    }
    return u < depth * 0.5 ? 2
        : u < depth + width * 0.5 ? 3
        : u < depth * 1.5 + width ? 4 : 5;
}

int equipment3dUvCorner(vec2 uv, vec2 middle, bool upper) {
    bool right = uv.x > middle.x;
    bool top = upper ? uv.y > middle.y : uv.y < middle.y;
    return right ? (top ? 0 : 3) : (top ? 1 : 2);
}

Equipment3dFace equipment3dCarrierFace(Equipment3dFace inputFace, int layerType, int part, bool flipXY,
    vec2 uvDimensions, inout int geometryFace) {
    vec2 uvMin = min(min(inputFace.uvs[0], inputFace.uvs[1]), min(inputFace.uvs[2], inputFace.uvs[3]));
    if (layerType == EQUIPMENT3D_LAYER_HUMANOID && part == 1 && uvMin.x * uvDimensions.x >= 32.0) {
        inputFace.valid = false;
        return inputFace;
    }
    vec2 uvMax = max(max(inputFace.uvs[0], inputFace.uvs[1]), max(inputFace.uvs[2], inputFace.uvs[3]));
    vec4 uvBox = equipment3dCarrierUvBox(layerType, part, uvMin * uvDimensions);
    if (uvBox.z <= 0.0 || uvBox.w <= 0.0) return inputFace;
    geometryFace = equipment3dBoxFaceIndex(uvMin * uvDimensions, uvBox);
    vec2 middle = (uvMin + uvMax) * 0.5;
    Equipment3dFace face = inputFace;
    int found = 0;
    for (int k = 0; k < 4; ++k) {
        int corner = equipment3dUvCorner(inputFace.uvs[k], middle, geometryFace == 1);
        if (flipXY) corner = 3 - corner;
        // Fixed destinations let the driver keep the corners in registers. Only positions are used after this step.
        if (corner == 0) {
            face.corners[0] = inputFace.corners[k];
        }
        if (corner == 1) {
            face.corners[1] = inputFace.corners[k];
        }
        if (corner == 2) {
            face.corners[2] = inputFace.corners[k];
        }
        if (corner == 3) {
            face.corners[3] = inputFace.corners[k];
        }
        found |= 1 << corner;
    }
    face.valid = inputFace.valid && found == 15;
    return face;
}

uvec4 equipment3dFaceLanes(out bool complete, out uvec4 activeLanes, bool positionsOnly) {
    int localCorner = (EQUIPMENT3D_VERTEX_ID - gl_BaseVertexARB) & 3;
    int firstLane = int(gl_SubgroupInvocationID) - localCorner;
    ivec3 id = ivec3(EQUIPMENT3D_VERTEX_ID, EQUIPMENT3D_INSTANCE_ID, gl_DrawIDARB);
    ivec4 run = ivec4(id.x - int(gl_SubgroupInvocationID), id.yz, gl_BaseVertexARB);
    ivec4 first = subgroupBroadcastFirst(run);
    activeLanes = subgroupBallot(true);
    uvec4 lanes = uvec4(gl_SubgroupInvocationID);
    int found = 0;

    // With a constant vertex-to-lane offset the ballot also identifies every missing corner.
    if (subgroupBallot(run != first) == uvec4(0u)) {
        for (int corner = 0; corner < 4; ++corner) {
            uint lane = uint(firstLane + corner);
            if (lane < gl_SubgroupSize && subgroupBallotBitExtract(activeLanes, lane)) {
                lanes[corner] = lane;
                found |= 1 << corner;
            }
        }
        if (positionsOnly) {
            activeLanes = subgroupBallot(localCorner != 2);
        }
    } else {
        int faceBase = id.x - localCorner;
        int consecutive = 0;
        for (uint lane = 0u; lane < gl_SubgroupSize; ++lane) {
            if (subgroupBallotBitExtract(activeLanes, lane)) {
                ivec3 identity = subgroupBroadcast(id, lane);
                int corner = identity.x - faceBase;
                if (identity.yz == id.yz && corner >= 0 && corner < 4) {
                    lanes[corner] = lane;
                    found |= 1 << corner;
                    if (int(lane) == firstLane + corner) {
                        consecutive |= 1 << corner;
                    }
                }
            }
        }
        // Keep contiguous duplicates only if every invocation found its own four lanes.
        // Otherwise the last matching lane wins, as in the native shuffle path.
        if (subgroupBallot(consecutive != 15) == uvec4(0u)) {
            lanes = uvec4(firstLane) + uvec4(0u, 1u, 2u, 3u);
        }
    }
    complete = found == 15;
    return lanes;
}

bool equipment3dFaceHasArea(vec3 corner0, vec3 corner1, vec3 corner3) {
    vec3 width = corner0 - corner1;
    vec3 area = cross(width, corner0 - corner3);
    return dot(width, width) > 1e-16 && dot(area, area) > 1e-20;
}

bool equipment3dHasFace() {
    bool complete;
    uvec4 activeLanes;
    uvec4 lanes = equipment3dFaceLanes(complete, activeLanes, true);
    vec3 corner0 = Position;
    vec3 corner1 = Position;
    vec3 corner3 = Position;
    for (uint lane = 0u; lane < gl_SubgroupSize; ++lane) {
        if (subgroupBallotBitExtract(activeLanes, lane)) {
            vec3 position = subgroupBroadcast(Position, lane);
            if (lane == lanes.x) corner0 = position;
            if (lane == lanes.y) corner1 = position;
            if (lane == lanes.w) corner3 = position;
        }
    }
    return complete && equipment3dFaceHasArea(corner0, corner1, corner3);
}

Equipment3dFace equipment3dGatherFace() {
    Equipment3dFace face;
    uvec4 activeLanes;
    uvec4 lanes = equipment3dFaceLanes(face.complete, activeLanes, false);
    for (int corner = 0; corner < 4; ++corner) {
        face.lanes[corner] = lanes[corner];
        face.corners[corner] = Position;
        face.uvs[corner] = UV0;
    }

    // Broadcast each active source once. The lane selection above is allowed to differ per vertex.
    for (uint lane = 0u; lane < gl_SubgroupSize; ++lane) {
        if (subgroupBallotBitExtract(activeLanes, lane)) {
            vec3 position = subgroupBroadcast(Position, lane);
            vec2 uv = subgroupBroadcast(UV0, lane);
            for (int corner = 0; corner < 4; ++corner) {
                if (lane == lanes[corner]) {
                    face.corners[corner] = position;
                    face.uvs[corner] = uv;
                }
            }
        }
    }
    face.valid = face.complete && equipment3dFaceHasArea(face.corners[0], face.corners[1], face.corners[3]);
    return face;
}

#ifndef EQUIPMENT3D_NO_NEIGHBOURS
Equipment3dFace equipment3dExpandReinFace(Equipment3dFace face, int layerType, vec2 uvDimensions) {
    if (!face.complete || face.valid || layerType < EQUIPMENT3D_LAYER_HORSE_SADDLE
        || layerType > EQUIPMENT3D_LAYER_ZOMBIE_HORSE_SADDLE) return face;
    int ordinal = ((EQUIPMENT3D_VERTEX_ID - gl_BaseVertexARB) % 24) / 4;
    if (ordinal != 0 && ordinal != 5) return face;
    vec2 minimum = min(min(face.uvs[0], face.uvs[1]), min(face.uvs[2], face.uvs[3])) * uvDimensions;
    vec2 maximum = max(max(face.uvs[0], face.uvs[1]), max(face.uvs[2], face.uvs[3])) * uvDimensions;
    vec2 expectedMin = ordinal == 0 ? vec2(48.0, 2.0) : vec2(64.0, 18.0);
    vec2 expectedMax = ordinal == 0 ? vec2(48.0, 18.0) : vec2(64.0, 21.0);
    if (any(greaterThan(abs(minimum - expectedMin), vec2(0.001)))
        || any(greaterThan(abs(maximum - expectedMax), vec2(0.001)))) return face;
    vec3 heightEdge = face.corners[0] - face.corners[3];
    vec3 widthDirection = cross(heightEdge, Normal);
    if (dot(widthDirection, widthDirection) <= 1e-20) return face;
    vec3 widthEdge = normalize(widthDirection) * length(heightEdge) / (ordinal == 0 ? 4.0 : 0.75);
    if (ordinal == 0) {
        face.corners[0] += widthEdge;
        face.corners[3] += widthEdge;
    } else {
        face.corners[1] -= widthEdge;
        face.corners[2] -= widthEdge;
    }
    face.valid = true;
    return face;
}
#include <minecraft:equipment3d_equipment.glsl>
#endif
#endif

ivec4 equipment3dReadMetadata(ivec2 metadataOrigin, int texelOffset) {
    return ivec4(
        texelFetch(Sampler0, metadataOrigin + ivec2(texelOffset, 0), 0)
            * EQUIPMENT3D_TEXEL_CHANNEL_SCALE + EQUIPMENT3D_TEXEL_ROUNDING_BIAS
    );
}

vec3 equipment3dDecodeNormal(ivec4 packedNormal) {
    if (all(equal(packedNormal, ivec4(0)))) return vec3(0.0);
    float encodedX = (packedNormal.r * EQUIPMENT3D_BYTE_BASE + packedNormal.g) * (2.0 / 65535.0) - 1.0;
    float encodedY = (packedNormal.b * EQUIPMENT3D_BYTE_BASE + packedNormal.a) * (2.0 / 65535.0) - 1.0;
    vec3 normal = vec3(encodedX, encodedY, 1.0 - abs(encodedX) - abs(encodedY));
    float fold = max(-normal.z, 0.0);
    normal.x += normal.x >= 0.0 ? -fold : fold;
    normal.y += normal.y >= 0.0 ? -fold : fold;
    return normalize(normal);
}

vec3 equipment3dReadNormal(int index) {
    ivec4 packedNormal = ivec4(texelFetch(Sampler0, ivec2(index, 0), 0)
        * EQUIPMENT3D_TEXEL_CHANNEL_SCALE + EQUIPMENT3D_TEXEL_ROUNDING_BIAS);
    return equipment3dDecodeNormal(packedNormal);
}

void equipment3dReadVertex(ivec3 address, int firstRow, int vertexIndex, out vec3 position, out vec2 uv) {
    int pixel = vertexIndex * 3;
    int atlasWidth = address.x;
    int row = address.z == 0 ? pixel / atlasWidth : pixel >> (address.z + 4);
    int col = pixel - row * atlasWidth;
    row += firstRow;
    // Vertices past the last row continue in the unused prefix of the calibration row.
    int nextRow = row + 1 == address.y ? 1 : row + 1;
    row = row == address.y ? 1 : row;
    ivec2 first = ivec2(col, row);
    ivec2 second = col + 1 < atlasWidth ? ivec2(col + 1, row) : ivec2(0, nextRow);
    ivec2 third = col + 2 < atlasWidth ? ivec2(col + 2, row) : ivec2(col + 2 - atlasWidth, nextRow);
    ivec4 a = ivec4(texelFetch(Sampler0, first, 0) * 255.0 + 0.5);
    ivec4 b = ivec4(texelFetch(Sampler0, second, 0) * 255.0 + 0.5);
    ivec4 c = ivec4(texelFetch(Sampler0, third, 0) * 255.0 + 0.5);
    ivec3 packedPosition = ivec3(
        (a.r << 12) | (a.g << 4) | (a.b >> 4),
        ((a.b & 15) << 16) | (a.a << 8) | b.r,
        (b.g << 12) | (b.b << 4) | (b.a >> 4)
    );
    position = vec3(packedPosition) / EQUIPMENT3D_POSITION_SCALE - vec3(EQUIPMENT3D_POSITION_BIAS);
    uv = vec2(c.rb * EQUIPMENT3D_BYTE_BASE + c.ga) / EQUIPMENT3D_UV_NORMALIZATION;
}
