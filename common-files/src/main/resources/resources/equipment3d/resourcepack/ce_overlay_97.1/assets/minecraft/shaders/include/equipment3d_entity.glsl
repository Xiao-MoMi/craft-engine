#if defined(PER_FACE_LIGHTING) || !defined(NO_CARDINAL_LIGHTING)
#include <minecraft:light.glsl>
#endif
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:sample_lightmap.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec3 Normal;

uniform sampler2D Sampler0;
#if !defined(NO_OVERLAY) && !defined(OIT_ALPHA_ONLY)
uniform sampler2D Sampler1;
#endif
#if !defined(EMISSIVE) && !defined(OIT_ALPHA_ONLY)
uniform sampler2D Sampler2;
#endif

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
#ifdef PER_FACE_LIGHTING
layout(location = 2) out vec4 vertexPerFaceColorBack;
layout(location = 3) out vec4 vertexPerFaceColorFront;
#else
layout(location = 2) out vec4 vertexColor;
#endif
layout(location = 4) out vec4 lightColor;
layout(location = 5) out vec4 overlayColor;
layout(location = 6) out vec2 texCoord;
#ifdef GLINT
layout(location = 7) out vec2 texCoordGlint;
#endif
#ifndef EQUIPMENT3D_NO_ANIMATION
layout(location = 8) out vec2 equipment3dNextTexCoord;
#endif
#if !defined(EQUIPMENT3D_NO_MASKS) || !defined(EQUIPMENT3D_NO_ANIMATION)
layout(location = 9) flat out vec4 equipment3dTint;
#endif
layout(location = 10) flat out int equipment3dMode;
layout(location = 11) noperspective out float equipment3dGeometryInvalid;
#ifndef EQUIPMENT3D_NO_MASKS
layout(location = 12) flat out vec2 equipment3dAnimationMasks;
#endif
#define equipment3dFrameBlend equipment3dTint.a
#if defined(GLINT) && !defined(OIT_ALPHA_ONLY)
#define EQUIPMENT3D_GLINT_UV
vec2 equipment3dGlintSize;
vec2 equipment3dGlintJitter;
#endif

#ifdef EQUIPMENT3D_SUBGROUP_SUPPORTED
#include <minecraft:equipment3d_subgroup.glsl>
#endif
#include <minecraft:equipment3d_tools.glsl>
#include <minecraft:equipment3d_animation.glsl>

invariant gl_Position;

void main() {
    vec3 transformedPosition = Position;
    vec3 equipment3dFaceNormal = Normal;

    texCoord = UV0;
#ifdef EQUIPMENT3D_GLINT_UV
    texCoordGlint = UV0;
#endif
    lightColor = vec4(1);
    overlayColor = vec4(1);
#ifdef APPLY_TEXTURE_MATRIX
    texCoord = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;
#endif

#include <minecraft:equipment3d_main.glsl>

    if (equipment3dHidden) {
        gl_Position = vec4(-3.0, -3.0, -3.0, 1.0);
        return;
    }

#if !defined(NO_OVERLAY) && !defined(OIT_ALPHA_ONLY)
    overlayColor = texelFetch(Sampler1, UV1, 0);
#endif

#ifdef OIT_ALPHA_ONLY
#ifdef PER_FACE_LIGHTING
    vertexPerFaceColorBack = Color;
    vertexPerFaceColorFront = Color;
#else
    vertexColor = Color;
#endif
#else
    if (equipment3dMode == 0) {
#ifdef PER_FACE_LIGHTING
        vec2 directionalLight = minecraft_compute_light(Light0_Direction, Light1_Direction, Normal);
        vertexPerFaceColorBack = minecraft_mix_light_separate(-directionalLight, Color);
        vertexPerFaceColorFront = minecraft_mix_light_separate(directionalLight, Color);
#elif defined(NO_CARDINAL_LIGHTING)
        vertexColor = Color;
#else
        vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, Normal, Color);
#endif
    } else {
        vec4 equipment3dFaceLight = vec4(1.0);
#if defined(PER_FACE_LIGHTING) || !defined(NO_CARDINAL_LIGHTING)
        if (!equipment3dFullbright) {
            equipment3dFaceLight = minecraft_mix_light(
                Light0_Direction,
                Light1_Direction,
                equipment3dFaceNormal,
                overlayColor
            );
        }
#endif
#ifdef PER_FACE_LIGHTING
        vertexPerFaceColorBack = equipment3dFaceLight;
        vertexPerFaceColorFront = equipment3dFaceLight;
#else
        vertexColor = equipment3dFaceLight;
#endif
    }

#endif

#if !defined(EMISSIVE) && !defined(OIT_ALPHA_ONLY)
    if (!equipment3dFullbright) {
        lightColor = sample_lightmap(Sampler2, UV2);
    }
#endif

#if defined(GLINT) && !defined(OIT_ALPHA_ONLY)
    texCoordGlint = (TextureMat * vec4(texCoordGlint, 0.0, 1.0)).xy;
#endif

    gl_Position = ProjMat * ModelViewMat * vec4(transformedPosition, 1.0);
#ifndef OIT_ALPHA_ONLY
    sphericalVertexDistance = fog_spherical_distance(transformedPosition);
    cylindricalVertexDistance = fog_cylindrical_distance(transformedPosition);
#endif
}
