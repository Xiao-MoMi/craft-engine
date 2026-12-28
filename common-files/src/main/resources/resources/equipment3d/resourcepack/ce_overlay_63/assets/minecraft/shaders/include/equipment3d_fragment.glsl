vec4 equipment3dLight(vec4 color, bool emissive) {
#ifndef OIT_ALPHA_ONLY
#ifdef PER_FACE_LIGHTING
    color *= vertexPerFaceColorFront;
#else
    color *= vertexColor;
#endif
    if (!emissive) color *= lightColor;
#endif
    if (emissive) color.a = 1.0;
    return color;
}

#ifndef EQUIPMENT3D_NO_MASKS
vec4 equipment3dShadeFrame(vec4 color, vec2 uv, float maskOffset) {
#ifdef OIT_ALPHA_ONLY
    if (color.a == 0.0 || color.a == 1.0) return color;
#endif
    vec2 mask = vec2(0.0);
    if (color.a > 0.0 && maskOffset > -1.5) {
        mask = texture(Sampler0, vec2(uv.x, uv.y + maskOffset)).rg;
    }
    if (mask.g > 0.0) {
#ifndef OIT_ALPHA_ONLY
        color.rgb *= equipment3dTint.rgb;
#endif
        color.a = 1.0;
    }
    return equipment3dLight(color, mask.r > 0.0);
}
#endif

vec4 equipment3dShade(vec4 color) {
#ifndef EQUIPMENT3D_NO_MASKS
    if (equipment3dMode == 1) return equipment3dLight(color, false);
    color = equipment3dShadeFrame(color, texCoord, equipment3dAnimationMasks.x);
#else
    color = equipment3dLight(color, false);
#endif
#ifndef EQUIPMENT3D_NO_ANIMATION
    float blend = equipment3dTint.a;
    if (blend > 0.0) {
        vec4 nextColor = texture(Sampler0, equipment3dNextTexCoord);
#ifdef OIT_ADDITIVE
        nextColor.a = min(0.99, nextColor.a);
#endif
#ifndef EQUIPMENT3D_NO_MASKS
        nextColor = equipment3dShadeFrame(nextColor, equipment3dNextTexCoord, equipment3dAnimationMasks.y);
#else
        nextColor = equipment3dLight(nextColor, false);
#endif
        float alpha = mix(color.a, nextColor.a, blend);
#ifndef OIT_ALPHA_ONLY
        vec3 premultiplied = mix(color.rgb * color.a, nextColor.rgb * nextColor.a, blend);
        color.rgb = alpha > 0.0 ? premultiplied / alpha : vec3(0.0);
#endif
        color.a = alpha;
    }
#endif
    return color;
}
