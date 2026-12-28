#version 330
#extension GL_ARB_separate_shader_objects : require

#ifdef GLINT
#include <minecraft:globals.glsl>
#endif
#include <minecraft:oit.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;
#ifdef DISSOLVE
uniform sampler2D DissolveMaskSampler;
#endif
#ifdef GLINT
uniform sampler2D GlintSampler;
#endif

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
#ifdef PER_FACE_LIGHTING
layout(location = 2) in vec4 vertexPerFaceColorBack;
layout(location = 3) in vec4 vertexPerFaceColorFront;
#else
layout(location = 2) in vec4 vertexColor;
#endif
layout(location = 4) in vec4 lightColor;
layout(location = 5) in vec4 overlayColor;
layout(location = 6) in vec2 texCoord;
#ifdef GLINT
layout(location = 7) in vec2 texCoordGlint;
#endif
#ifndef EQUIPMENT3D_NO_ANIMATION
layout(location = 8) in vec2 equipment3dNextTexCoord;
#endif
#if !defined(EQUIPMENT3D_NO_MASKS) || !defined(EQUIPMENT3D_NO_ANIMATION)
layout(location = 9) flat in vec4 equipment3dTint;
#endif
layout(location = 10) flat in int equipment3dMode;
layout(location = 11) noperspective in float equipment3dGeometryInvalid;
#ifndef EQUIPMENT3D_NO_MASKS
layout(location = 12) flat in vec2 equipment3dAnimationMasks;
#endif

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

#include <minecraft:equipment3d_fragment.glsl>

void main() {
    if (equipment3dMode != 0) {
#ifndef EQUIPMENT3D_RENDER_BACK_FACES
        if (!gl_FrontFacing) discard;
#endif
        if (equipment3dGeometryInvalid > 0.0) discard;
    }
    vec4 finalColor = texture(Sampler0, texCoord);
#ifdef OIT_ADDITIVE
    finalColor.a = min(0.99, finalColor.a);
#endif
#ifdef ALPHA_CUTOUT
    if (equipment3dMode == 0 && finalColor.a < ALPHA_CUTOUT) discard;
#endif
    if (equipment3dMode != 0) {
        finalColor = equipment3dShade(finalColor);
    } else {
#ifdef PER_FACE_LIGHTING
        vec4 faceVertexColor = gl_FrontFacing ? vertexPerFaceColorFront : vertexPerFaceColorBack;
#else
        vec4 faceVertexColor = vertexColor;
#endif
#ifdef DISSOLVE
        if (faceVertexColor.a < texture(DissolveMaskSampler, texCoord).a) {
            discard;
        }
        faceVertexColor.a = 1.0;
#endif
        finalColor *= faceVertexColor * ColorModulator;
    }

#ifdef ALPHA_CUTOUT
    if (equipment3dMode != 0 && finalColor.a < ALPHA_CUTOUT) {
        discard;
    }
#endif

#ifdef GLINT
    finalColor.a = max(finalColor.a, GlintAlpha);
#endif

#ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, finalColor.a);
#else
#ifndef NO_OVERLAY
    finalColor.rgb = mix(overlayColor.rgb, finalColor.rgb, overlayColor.a);
#endif
#ifndef EMISSIVE
    if (equipment3dMode == 0) {
        finalColor *= lightColor;
    }
#endif
#ifdef GLINT
    vec4 glintColor = GlintAlpha * texture(GlintSampler, texCoordGlint);
    finalColor.rgb += glintColor.rgb * glintColor.rgb;
#endif
#ifdef OIT_ACCUMULATE
    finalColor = sampleColorForAccumulation(finalColor);
    vec4 fogColor = vec4(FogColor.rgb * finalColor.a, FogColor.a);
#else
    vec4 fogColor = FogColor;
#endif
    fragColor = apply_fog(
        finalColor,
        sphericalVertexDistance,
        cylindricalVertexDistance,
        FogEnvironmentalStart,
        FogEnvironmentalEnd,
        FogRenderDistanceStart,
        FogRenderDistanceEnd,
        fogColor
    );
#endif
}
