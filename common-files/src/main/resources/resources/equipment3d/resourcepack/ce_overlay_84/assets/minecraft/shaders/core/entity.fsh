#version 150

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;

in float sphericalVertexDistance;
in float cylindricalVertexDistance;
#ifdef PER_FACE_LIGHTING
in vec4 vertexPerFaceColorBack;
in vec4 vertexPerFaceColorFront;
#else
in vec4 vertexColor;
#endif
in vec4 lightColor;
in vec4 overlayColor;
in vec2 texCoord;
#ifndef EQUIPMENT3D_NO_ANIMATION
in vec2 equipment3dNextTexCoord;
#endif
#if !defined(EQUIPMENT3D_NO_MASKS) || !defined(EQUIPMENT3D_NO_ANIMATION)
flat in vec4 equipment3dTint;
#endif
flat in int equipment3dMode;
noperspective in float equipment3dGeometryInvalid;
#ifndef EQUIPMENT3D_NO_MASKS
flat in vec2 equipment3dAnimationMasks;
#endif

out vec4 fragColor;

#moj_import <equipment3d_fragment.glsl>

void main() {
    if (equipment3dMode != 0) {
#ifndef EQUIPMENT3D_RENDER_BACK_FACES
        if (!gl_FrontFacing) discard;
#endif
        if (equipment3dGeometryInvalid > 0.0) discard;
    }
    vec4 finalColor = texture(Sampler0, texCoord);
    if (equipment3dMode != 0) {
        finalColor = equipment3dShade(finalColor);
    } else {
#ifndef EMISSIVE
        finalColor *= lightColor;
#endif
#ifdef PER_FACE_LIGHTING
        finalColor *= gl_FrontFacing ? vertexPerFaceColorFront : vertexPerFaceColorBack;
#else
        finalColor *= vertexColor;
#endif
        finalColor *= ColorModulator;
    }

#ifdef ALPHA_CUTOUT
    if (finalColor.a < ALPHA_CUTOUT) {
        discard;
    }
#endif

#ifndef NO_OVERLAY
    finalColor.rgb = mix(overlayColor.rgb, finalColor.rgb, overlayColor.a);
#endif

    fragColor = apply_fog(
        finalColor,
        sphericalVertexDistance,
        cylindricalVertexDistance,
        FogEnvironmentalStart,
        FogEnvironmentalEnd,
        FogRenderDistanceStart,
        FogRenderDistanceEnd,
        FogColor
    );
}
