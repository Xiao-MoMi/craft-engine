#define EQUIPMENT3D_METADATA_HEADER_TEXELS 5
#define EQUIPMENT3D_CALIBRATION_TEXELS 5
#define EQUIPMENT3D_VERTICES_PER_FACE 4
#define EQUIPMENT3D_FACES_PER_CARRIER 6
#define EQUIPMENT3D_VERTICES_PER_CARRIER 24
#define EQUIPMENT3D_VARIANT_SKELETON 254
#define EQUIPMENT3D_MODEL_MARKER_ALPHA 250
#define EQUIPMENT3D_FALLBACK_MARKER_ALPHA 252
#define EQUIPMENT3D_NEIGHBOUR_FALLBACK_ALPHA 251
#define EQUIPMENT3D_MASK_PRESENT 64
#define EQUIPMENT3D_ANIMATION_PRESENT 128
#define EQUIPMENT3D_CARRIER_FACE_EAST 2
#define EQUIPMENT3D_CARRIER_FACE_DOWN 3
#define EQUIPMENT3D_CARRIER_FACE_WEST 4
#define EQUIPMENT3D_CARRIER_FACE_SOUTH 5
#define EQUIPMENT3D_MARKER_COLOR ivec3(11, 45, 14)
#define EQUIPMENT3D_UV_JITTER_SCALE 0.0001

bool equipment3dHidden = false;
bool equipment3dFullbright = false;
equipment3dMode = 0;
equipment3dGeometryInvalid = 0.0;
#ifndef EQUIPMENT3D_NO_ANIMATION
equipment3dNextTexCoord = vec2(0.0);
#endif
#ifndef EQUIPMENT3D_NO_MASKS
equipment3dAnimationMasks = vec2(-2.0);
#endif
#if !defined(EQUIPMENT3D_NO_MASKS) || !defined(EQUIPMENT3D_NO_ANIMATION)
equipment3dTint = vec4(Color.rgb, 0.0);
#endif

ivec4 equipment3dMarker = equipment3dReadMetadata(ivec2(0), 0);
if (equipment3dMarker.rgb == EQUIPMENT3D_MARKER_COLOR && equipment3dMarker.a == EQUIPMENT3D_MODEL_MARKER_ALPHA) {
#ifdef EQUIPMENT3D_SUBGROUP_SUPPORTED
    ivec2 metadataOrigin = ivec2(0);
    ivec4 modelHeader = equipment3dReadMetadata(metadataOrigin, 1);
    int equipmentLayerType = modelHeader.r & 31;
    int widthShift = modelHeader.r >> 5;
    bool usesHumanoidCarrier = equipmentLayerType == EQUIPMENT3D_LAYER_HUMANOID
        || equipmentLayerType == EQUIPMENT3D_LAYER_HUMANOID_LEGGINGS
        || equipmentLayerType == EQUIPMENT3D_LAYER_HUMANOID_BABY;
    vec2 carrierUvDimensions = vec2(max(modelHeader.b, 1), max(modelHeader.a, 1));
    int carrierCount = max(modelHeader.g & 63, 1);
    int verticesPerDraw = carrierCount * EQUIPMENT3D_VERTICES_PER_CARRIER;
    int drawVertexIndex = (EQUIPMENT3D_VERTEX_ID - gl_BaseVertexARB) % verticesPerDraw;
    int carrierFaceIndex = drawVertexIndex / EQUIPMENT3D_VERTICES_PER_FACE;
    int carrierIndex = carrierFaceIndex / EQUIPMENT3D_FACES_PER_CARRIER;
    int carrierFace = carrierFaceIndex % EQUIPMENT3D_FACES_PER_CARRIER;
    int geometryFace = carrierFace;
    int packedFaceSlot = carrierFace == EQUIPMENT3D_CARRIER_FACE_DOWN ? 0
        : carrierFace == EQUIPMENT3D_CARRIER_FACE_SOUTH ? 1
        : carrierFace == EQUIPMENT3D_CARRIER_FACE_EAST ? 2
        : carrierFace == EQUIPMENT3D_CARRIER_FACE_WEST ? 3 : carrierFace + 4;
#ifndef EQUIPMENT3D_NO_NEIGHBOURS
    bool neighbourLookup = equipment3dUsesNeighbourLookup(equipmentLayerType);
    bool uniqueSides = (modelHeader.g & 128) != 0;
    Equipment3dFace boundaryCarrier = Equipment3dFace(
        uint[4](0u, 0u, 0u, 0u),
        vec3[4](vec3(0.0), vec3(0.0), vec3(0.0), vec3(0.0)),
        vec2[4](vec2(0.0), vec2(0.0), vec2(0.0), vec2(0.0)),
        false,
        false
    );
    if (neighbourLookup) {
        if (gl_SubgroupSize < 16u) {
            carrierIndex = -1;
        } else if (uniqueSides) {
            carrierIndex = -1;
            if (carrierFace >= 2) {
                // Preserve submission order even when the renderer swaps the east and west faces.
                packedFaceSlot = carrierFace - 2;
                boundaryCarrier = equipment3dGatherFace();
                carrierIndex = equipment3dUniqueSideCarrier(equipmentLayerType, carrierUvDimensions, boundaryCarrier);
            }
        } else {
            packedFaceSlot = 0;
            boundaryCarrier = equipment3dGatherFace();
            boundaryCarrier = equipment3dExpandReinFace(boundaryCarrier, equipmentLayerType, carrierUvDimensions);
            carrierIndex = equipment3dNeighbourCarrier(equipmentLayerType, carrierCount, carrierUvDimensions,
                boundaryCarrier, geometryFace);
        }
    }
#else
    const bool uniqueSides = false;
#endif

    if (usesHumanoidCarrier && carrierCount >= 3) {
        int entityVariant = int(
            Color.r * EQUIPMENT3D_TEXEL_CHANNEL_SCALE + EQUIPMENT3D_TEXEL_ROUNDING_BIAS
        );
        if (entityVariant == EQUIPMENT3D_VARIANT_SKELETON) {
            if (carrierIndex == 1) carrierIndex = 2;
            else if (carrierIndex == 2) carrierIndex = 1;
        }
    }

    int controlOffset = EQUIPMENT3D_METADATA_HEADER_TEXELS + carrierIndex;
    int faceVertexIndex = drawVertexIndex & 3;
    ivec4 control = ivec4(0);
    if (carrierIndex >= 0 && carrierIndex < carrierCount) {
        control = equipment3dReadMetadata(metadataOrigin, controlOffset);
    }
    int slotBit = 1 << packedFaceSlot;
    if ((control.g & slotBit) == 0) {
        equipment3dHidden = true;
    } else {
#ifdef EQUIPMENT3D_NO_NEIGHBOURS
        Equipment3dFace carrier = equipment3dGatherFace();
#else
        Equipment3dFace carrier;
        if (neighbourLookup) carrier = boundaryCarrier;
        else carrier = equipment3dGatherFace();
#endif
        bool flipCarrierXY = (control.b & 128) != 0;
        if (carrier.valid) {
            carrier = equipment3dCarrierFace(carrier, equipmentLayerType, control.a & 15, flipCarrierXY,
                carrierUvDimensions, geometryFace);
        }
        equipment3dMode = 1;
        if (!carrier.valid) {
            equipment3dGeometryInvalid = 1.0;
        } else {
            // Row one packs only active carriers. The high nibble selects the calibration record.
            ivec2 atlasDimensions = textureSize(Sampler0, 0);
            ivec2 calibration = ivec2(atlasDimensions.x - ((control.a >> 4) + 1) * EQUIPMENT3D_CALIBRATION_TEXELS, 1);
            int modelFaceIndex = control.r + packedFaceSlot - (packedFaceSlot >= 4 ? (control.b & 64) >> 5 : 0);
            equipment3dFullbright = (control.b & slotBit) != 0;
            ivec4 calibration0 = equipment3dReadMetadata(calibration, 0);
            ivec4 calibration1 = equipment3dReadMetadata(calibration, 1);
            ivec4 span = equipment3dReadMetadata(calibration, 3);
            bool side = geometryFace == EQUIPMENT3D_CARRIER_FACE_EAST || geometryFace == EQUIPMENT3D_CARRIER_FACE_WEST;
            float carrierFaceSpan = float(side ? span.b * 256 + span.a : span.r * 256 + span.g) / 256.0;
            vec3 carrierWidthEdge = carrier.corners[0] - carrier.corners[1];
            float carrierWidth = length(carrierWidthEdge);
            float modelScale = carrierWidth * 16.0 / carrierFaceSpan;
            ivec3 packedOffset = ivec3(calibration0.rb * 256 + calibration0.ga, calibration1.r * 256 + calibration1.g);
            vec3 carrierOffset = vec3((packedOffset << 16) >> 16) / EQUIPMENT3D_POSITION_SCALE;
            vec2 anchorDepth = vec2(0.0);
            if (uniqueSides || geometryFace == EQUIPMENT3D_CARRIER_FACE_SOUTH || geometryFace == EQUIPMENT3D_CARRIER_FACE_WEST) {
                ivec4 anchors = equipment3dReadMetadata(calibration, 2);
                anchorDepth = vec2(((anchors.rb * 256 + anchors.ga) << 16) >> 16) / EQUIPMENT3D_POSITION_SCALE;
            }
            if (uniqueSides && geometryFace != EQUIPMENT3D_CARRIER_FACE_SOUTH) {
                // Match the quantized south anchor used by the original single-face layers.
                vec2 spans = vec2(span.rb * 256 + span.ga) / 256.0;
                anchorDepth.y = spans.x / spans.y;
                carrierOffset.z += (anchorDepth.x * spans.x - spans.y) / 16.0;
            }

            vec2 inverseAtlasDimensions = 1.0 / vec2(atlasDimensions);
            ivec2 heights = equipment3dPair(equipment3dReadMetadata(metadataOrigin, 2));
            ivec2 modelDimensions = ivec2(max(256, atlasDimensions.x), heights.x);
            if ((modelHeader.g & 64) != 0) {
                modelDimensions.x = equipment3dReadMetadata(metadataOrigin, 3).a * 256 + equipment3dReadMetadata(metadataOrigin, 4).a;
            }
            vec3 modelOffset;
            vec2 modelUv;
            equipment3dReadVertex(ivec3(atlasDimensions, widthShift), heights.y + 2, modelFaceIndex * 4 + faceVertexIndex, modelOffset, modelUv);
            vec2 cornerJitter = vec2(faceVertexIndex, (faceVertexIndex + 1) & 3);
            vec2 uvJitter = inverseAtlasDimensions * cornerJitter * EQUIPMENT3D_UV_JITTER_SCALE;
            vec2 modelPixel = vec2(0, 2) + modelUv * vec2(modelDimensions);
            texCoord = modelPixel * inverseAtlasDimensions + uvJitter;
#ifdef EQUIPMENT3D_GLINT_UV
            equipment3dGlintSize = vec2(modelDimensions.x, equipment3dPointer(equipment3dReadMetadata(metadataOrigin, 4)));
            vec2 inverseGlintSize = 1.0 / equipment3dGlintSize;
            equipment3dGlintJitter = inverseGlintSize * cornerJitter * EQUIPMENT3D_UV_JITTER_SCALE;
            texCoordGlint = modelPixel * inverseGlintSize + equipment3dGlintJitter;
#endif

#ifndef EQUIPMENT3D_NO_MASKS
            if ((control.g & EQUIPMENT3D_MASK_PRESENT) != 0) {
                ivec2 masks = equipment3dPair(equipment3dReadMetadata(calibration, 4));
                equipment3dAnimationMasks.x = float(masks.x != 0 ? masks.x : masks.y) * inverseAtlasDimensions.y;
                equipment3dMode = 2;
            }
#endif
#ifndef EQUIPMENT3D_NO_ANIMATION
            if ((control.g & EQUIPMENT3D_ANIMATION_PRESENT) != 0) {
                equipment3dAnimate(equipment3dReadMetadata(metadataOrigin, 3), modelFaceIndex, modelUv, modelDimensions, uvJitter);
                if (equipment3dFrameBlend > 0.0) equipment3dMode = 2;
            }
#endif
            modelOffset -= carrierOffset;
            if (flipCarrierXY) modelOffset.xy = -modelOffset.xy;

            vec3 modelCorner0 = carrier.corners[0];
            vec3 modelCorner1 = carrier.corners[1];
            vec3 modelCorner2 = carrier.corners[2];
            vec3 modelCorner3 = carrier.corners[3];
            vec3 basisX = carrierWidthEdge / carrierWidth;
            vec3 carrierHeightEdge = modelCorner0 - modelCorner3;
            vec3 basisY = normalize(carrierHeightEdge - dot(carrierHeightEdge, basisX) * basisX);
            vec3 basisNormal = cross(basisX, basisY);

            if (ProjMat[2][3] == 0.0) basisNormal = -basisNormal;

            bool verticalGeometry = geometryFace == 0 || geometryFace == 1;
            mat3 faceBasis = verticalGeometry
                ? equipment3dVerticalBasis(basisX, basisY, basisNormal, geometryFace == 1, flipCarrierXY)
                : geometryFace == EQUIPMENT3D_CARRIER_FACE_SOUTH
                ? mat3( basisX,  basisY,  basisNormal)
                : geometryFace == EQUIPMENT3D_CARRIER_FACE_EAST
                    ? mat3( basisNormal,  basisY, -basisX)
                : geometryFace == EQUIPMENT3D_CARRIER_FACE_WEST
                    ? mat3(-basisNormal,  basisY,  basisX)
                : mat3(-basisX, basisY, -basisNormal);
            modelOffset = faceBasis * modelOffset;

            vec3 faceAnchor;
            if (verticalGeometry) {
                float carrierHeight = float(calibration1.b * EQUIPMENT3D_BYTE_BASE + calibration1.a)
                    / (16.0 * float(EQUIPMENT3D_BYTE_BASE)) * modelScale;
                faceAnchor = equipment3dVerticalAnchor(modelCorner1, modelCorner2, basisNormal,
                    carrierHeight, geometryFace == 1, flipCarrierXY);
            } else if (geometryFace == EQUIPMENT3D_CARRIER_FACE_DOWN) {
                faceAnchor = modelCorner2;
            } else if (geometryFace == EQUIPMENT3D_CARRIER_FACE_EAST) {
                faceAnchor = modelCorner2 + carrierWidthEdge;
            } else if (geometryFace == EQUIPMENT3D_CARRIER_FACE_SOUTH) {
                faceAnchor = modelCorner2 + carrierWidthEdge
                    - anchorDepth.x * carrierWidth * basisNormal;
            } else {
                faceAnchor = modelCorner2 - anchorDepth.y * carrierWidth * basisNormal;
            }
            transformedPosition = faceAnchor + modelOffset * modelScale;

#if !defined(OIT_ALPHA_ONLY) && (defined(PER_FACE_LIGHTING) || !defined(NO_CARDINAL_LIGHTING))
            if (!equipment3dFullbright) {
                vec3 modelNormal = equipment3dReadNormal(EQUIPMENT3D_METADATA_HEADER_TEXELS + carrierCount + modelFaceIndex);
                if (flipCarrierXY) modelNormal.xy = -modelNormal.xy;
                equipment3dFaceNormal = faceBasis * modelNormal;
                if (ProjMat[2][3] == 0.0) equipment3dFaceNormal = -equipment3dFaceNormal;
            }
#endif
        }
    }
#else
    equipment3dHidden = true;
#endif
}
#ifdef EQUIPMENT3D_SUBGROUP_SUPPORTED
else if (equipment3dMarker.rgb == EQUIPMENT3D_MARKER_COLOR
    && (equipment3dMarker.a == EQUIPMENT3D_FALLBACK_MARKER_ALPHA
        || (equipment3dMarker.a == EQUIPMENT3D_NEIGHBOUR_FALLBACK_ALPHA && gl_SubgroupSize >= 16u))) {
    equipment3dHidden = equipment3dHasFace();
}
#endif
