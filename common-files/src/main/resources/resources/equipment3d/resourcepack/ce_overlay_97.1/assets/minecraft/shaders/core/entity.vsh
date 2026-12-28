#version 440
#extension GL_ARB_separate_shader_objects : require

// In 26.3 and 26.4 RenderPearl requires explicit depth on Apple Silicon. ShaderC's extension macros do not describe the device.
#if defined(RENDERPEARL_INSTANCE_INDEX_INCLUDES_BASE_INSTANCE) && !defined(RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE)
#if defined(GL_KHR_shader_subgroup_basic) && defined(GL_KHR_shader_subgroup_ballot) && defined(GL_KHR_shader_subgroup_shuffle) && defined(GL_ARB_shader_draw_parameters)
#define EQUIPMENT3D_SUBGROUP_SUPPORTED
#extension GL_KHR_shader_subgroup_ballot: enable
#extension GL_KHR_shader_subgroup_shuffle: enable
#extension GL_KHR_shader_subgroup_basic: enable
#extension GL_ARB_shader_draw_parameters: enable
#endif
#endif

#include <minecraft:equipment3d_entity.glsl>
