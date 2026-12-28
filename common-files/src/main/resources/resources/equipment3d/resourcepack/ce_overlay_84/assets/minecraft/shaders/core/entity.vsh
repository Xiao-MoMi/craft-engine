#version 330

#if !defined(VULKAN) && defined(GL_ARB_gpu_shader5)
#if defined(GL_KHR_shader_subgroup_basic) && defined(GL_KHR_shader_subgroup_ballot) && defined(GL_KHR_shader_subgroup_shuffle) && defined(GL_ARB_shader_draw_parameters)
#define EQUIPMENT3D_SUBGROUP_SUPPORTED
#extension GL_ARB_gpu_shader5: enable
#extension GL_KHR_shader_subgroup_ballot: enable
#extension GL_KHR_shader_subgroup_shuffle: enable
#extension GL_KHR_shader_subgroup_basic: enable
#extension GL_ARB_shader_draw_parameters: enable
#endif
#endif

#if defined(PER_FACE_LIGHTING) || !defined(NO_CARDINAL_LIGHTING)
#moj_import <minecraft:light.glsl>
#endif
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:globals.glsl>
#moj_import <minecraft:sample_lightmap.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler0;
#ifndef NO_OVERLAY
uniform sampler2D Sampler1;
#endif
#ifndef EMISSIVE
uniform sampler2D Sampler2;
#endif

out float sphericalVertexDistance;
out float cylindricalVertexDistance;
#ifdef PER_FACE_LIGHTING
out vec4 vertexPerFaceColorBack;
out vec4 vertexPerFaceColorFront;
#else
out vec4 vertexColor;
#endif
out vec4 lightColor;
out vec4 overlayColor;
out vec2 texCoord;
#ifndef EQUIPMENT3D_NO_ANIMATION
out vec2 equipment3dNextTexCoord;
#endif
#if !defined(EQUIPMENT3D_NO_MASKS) || !defined(EQUIPMENT3D_NO_ANIMATION)
flat out vec4 equipment3dTint;
#endif
flat out int equipment3dMode;
noperspective out float equipment3dGeometryInvalid;
#ifndef EQUIPMENT3D_NO_MASKS
flat out vec2 equipment3dAnimationMasks;
#endif
#define equipment3dFrameBlend equipment3dTint.a

#moj_import <equipment3d_tools.glsl>
#moj_import <equipment3d_animation.glsl>

void main() {
    vec3 transformedPosition = Position;
    vec3 equipment3dFaceNormal = Normal;

    texCoord = UV0;
    lightColor = vec4(1);
    overlayColor = vec4(1);
#ifdef APPLY_TEXTURE_MATRIX
    texCoord = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;
#endif

#moj_import <equipment3d_main.glsl>

    if (equipment3dHidden) {
        gl_Position = vec4(-3.0, -3.0, -3.0, 1.0);
        return;
    }

#ifndef NO_OVERLAY
    overlayColor = texelFetch(Sampler1, UV1, 0);
#endif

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

#ifndef EMISSIVE
    if (!equipment3dFullbright) {
        lightColor = sample_lightmap(Sampler2, UV2);
    }
#endif

    gl_Position = ProjMat * ModelViewMat * vec4(transformedPosition, 1.0);
    sphericalVertexDistance = fog_spherical_distance(transformedPosition);
    cylindricalVertexDistance = fog_cylindrical_distance(transformedPosition);
}
