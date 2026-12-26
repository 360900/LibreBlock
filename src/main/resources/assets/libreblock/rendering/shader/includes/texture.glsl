/*
 * LibreBlock
 * Copyright (C) 2020 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
#ifndef INCLUDE_LIBREBLOCK_TEXTURE
#define INCLUDE_LIBREBLOCK_TEXTURE

#ifdef DISABLE_MIPMAPS
#define FIXED_MIPMAP_LEVEL 0
#endif

// texture handle: array (bits 0 to 4), sampler flags (bits 5 and 6), own edge wrapping (bit 10), single mip level (bit 11), item cutout (bit 23) and uncut surface (bit 26) of a shader texture id (animation.glsl), see ShaderTextureIds
#define TEXTURE_ARRAY_MASK 31u
#define TEXTURE_LINEAR 32u
#define TEXTURE_CLAMP 64u
#define TEXTURE_SAMPLER_MASK 96u
#define TEXTURE_WRAP 1024u
#define TEXTURE_SINGLE_LEVEL 2048u
#define TEXTURE_CUTOUT 8388608u
#define TEXTURE_UNCUT 67108864u
#define TEXTURE_OPAQUE (TEXTURE_CUTOUT | TEXTURE_UNCUT)

#ifdef SINGLE_TEXTURE
uniform sampler2DArray uImage;
#elif !defined(DECLARED_TEXTURES)
#define DECLARED_TEXTURES
uniform sampler2DArray uTextures[TEXTURE_UNITS];
#endif

float texture_layer(uint id) {
    return float((id >> 12u) & 0x7FFu);
}

// Dedicated level-zero inputs with their own sampler, still using the layer from the texture id.
vec4 texture_layer_lod(sampler2DArray image, uint id, vec2 uv) {
    return textureLod(image, vec3(uv, texture_layer(id)), 0.0f);
}

#ifdef SINGLE_TEXTURE
#define TEXTURE_SELECT(index, op) return op(uImage);
#elif defined(UNIFORM_ARRAY_AS_ARRAY)
#define TEXTURE_SELECT(index, op) return op(uTextures[index]);
#else
#define TEXTURE_SELECT(index, op) TEXTURE_SWITCH(index, op)
#endif

lowp vec4 texture_lod(uint array, vec3 uv, float lod) {
    #define TEXTURE_OP(s) textureLod(s, uv, lod)
    TEXTURE_SELECT(array, TEXTURE_OP)
    #undef TEXTURE_OP
    return vec4(1.0f);
}

lowp vec4 texture_sample(uint array, vec3 uv) {
    #define TEXTURE_OP(s) texture(s, uv)
    TEXTURE_SELECT(array, TEXTURE_OP)
    #undef TEXTURE_OP
    return vec4(1.0f);
}

ivec2 texture_size(uint array) {
    #define TEXTURE_OP(s) textureSize(s, 0).xy
    TEXTURE_SELECT(array, TEXTURE_OP)
    #undef TEXTURE_OP
    return ivec2(1);
}

lowp vec4 texture_fetch(uint array, ivec3 coordinate) {
    #define TEXTURE_OP(s) texelFetch(s, coordinate, 0)
    TEXTURE_SELECT(array, TEXTURE_OP)
    #undef TEXTURE_OP
    return vec4(1.0f);
}

ivec4 texture_bytes(uint array, ivec3 coordinate) {
    #define TEXTURE_OP(s) ivec4(texelFetch(s, coordinate, 0) * 255.0f + 0.5f)
    TEXTURE_SELECT(array, TEXTURE_OP)
    #undef TEXTURE_OP
    return ivec4(0);
}

// rendering/textures rule 53, emulated on the layer, which repeats or clamps a smaller texture around it (TextureSampler.fill)

ivec2 texture_address(uint handle, ivec2 coordinate, ivec2 size) {
    if ((handle & TEXTURE_CLAMP) != 0u) return clamp(coordinate, ivec2(0), size - 1);
    return coordinate - size * ivec2(floor(vec2(coordinate) / vec2(size)));
}

// the texels a repeating texture wraps at: its own size, kept in the last texel of a layer its copies do not fill evenly, else the layer
ivec2 texture_period(uint handle, int layer, ivec2 size) {
    if ((handle & TEXTURE_WRAP) == 0u) return size;
    ivec4 bytes = texture_bytes(handle & TEXTURE_ARRAY_MASK, ivec3(size - 1, layer));
    return ivec2(bytes.r * 256 + bytes.g, bytes.b * 256 + bytes.a);
}

// the layer the hardware samples for an array coordinate: the nearest, so an interpolated layer still picks its own
int texture_layer_index(float layer) {
    return int(floor(layer + 0.5f));
}

vec3 texture_clamp(uint handle, vec3 uv) {
    if ((handle & TEXTURE_CLAMP) == 0u) return uv;
    vec2 edge = 0.5f / vec2(texture_size(handle & TEXTURE_ARRAY_MASK));
    return vec3(clamp(uv.xy, edge, 1.0f - edge), uv.z);
}

// level 0 without the hardware's filtering: the texel at uv, or with TEXTURE_LINEAR the four around it mixed
lowp vec4 texture_texels(uint handle, vec3 uv) {
    uint array = handle & TEXTURE_ARRAY_MASK;
    bool linear = (handle & TEXTURE_LINEAR) != 0u;
    ivec2 size = texture_size(array);
    vec2 position = linear ? uv.xy * vec2(size) - 0.5f : uv.xy * vec2(size);
    vec2 base = floor(position);
    vec2 f = position - base;
    int layer = texture_layer_index(uv.z);
    ivec2 period = texture_period(handle, layer, size);
    vec4 texels[4];
    // one fetch in a loop: every texture call inlines a sampler switch, slow to compile on llvmpipe
    int count = linear ? 4 : 1;
    for (int i = 0; i < count; i++) texels[i] = texture_fetch(array, ivec3(texture_address(handle, ivec2(base) + ivec2(i & 1, i >> 1), period), layer));
    if (!linear) return texels[0];
    return mix(mix(texels[0], texels[1], f.x), mix(texels[2], texels[3], f.x), f.y);
}

lowp vec4 getTexture(uint handle, vec3 uv, uint mipmapLevel) {
    if ((handle & (TEXTURE_LINEAR | TEXTURE_WRAP)) != 0u) return texture_texels(handle, uv);
    return texture_lod(handle & TEXTURE_ARRAY_MASK, texture_clamp(handle, uv), float(mipmapLevel));
}

lowp vec4 getTexture(uint handle, vec3 uv, int mipmapLevel) {
    return getTexture(handle, uv, uint(mipmapLevel));
}

lowp vec4 getTexture(uint handle, vec3 uv) {
    #ifdef FIXED_MIPMAP_LEVEL
    return getTexture(handle, uv, FIXED_MIPMAP_LEVEL);
    #else
    if ((handle & (TEXTURE_LINEAR | TEXTURE_WRAP)) != 0u) return texture_texels(handle, uv);
    // the fetch path above reads level 0 anyway
    uint array = handle & TEXTURE_ARRAY_MASK;
    vec3 clamped = texture_clamp(handle, uv);
    return (handle & TEXTURE_SINGLE_LEVEL) != 0u ? texture_lod(array, clamped, 0.0f) : texture_sample(array, clamped);
    #endif
}

#ifdef TERRAIN_SAMPLING
uniform bool uUseRGSS;

lowp vec4 texture_grad(uint array, vec3 uv, vec2 du, vec2 dv) {
    #define TEXTURE_OP(s) textureGrad(s, uv, du, dv)
    TEXTURE_SELECT(array, TEXTURE_OP)
    #undef TEXTURE_OP
    return vec4(1.0f);
}

// rendering/terrain rule 28, rendering/shaders-core rule 25: texel-snapped nearest sampling through the linear terrain sampler, blended into a rotated grid supersample with RGSS
lowp vec4 texture_terrain(uint handle, vec3 uv, vec2 du, vec2 dv) {
    uint array = handle & TEXTURE_ARRAY_MASK;
    bool single = (handle & TEXTURE_SINGLE_LEVEL) != 0u;
    vec2 s = 1.0f / vec2(texture_size(array));
    vec2 t = max(sqrt(du * du + dv * dv), vec2(1.0e-9f));
    vec2 c = round(uv.xy / s) - 0.5f;
    vec2 o = clamp((uv.xy / s - c - 0.5f) * s / t + 0.5f, 0.0f, 1.0f);
    vec3 snapped = vec3((c + o) * s, uv.z);
    #ifdef LLVMPIPE
    // One lookup for both mip levels; mix them here so the driver does not approximate a fractional level from gradients.
    float texel = min(s.x, s.y);
    float blend = uUseRGSS ? smoothstep(1.0f, 2.0f, max(t.x, t.y) / texel) : 0.0f;
    float lod = single || blend <= 0.0f ? 0.0f : max(0.0f, log2(sqrt(length(du) * length(dv)) / texel));
    float portion = fract(lod);
    vec2 level = s * exp2(floor(lod));
    vec4 nearest = vec4(0.0f);
    vec4 lower = vec4(0.0f);
    vec4 upper = vec4(0.0f);
    int count = blend > 0.0f ? (portion > 0.0f ? 9 : 5) : 1;
    for (int i = 0; i < count; i++) {
        int tap = (i - 1) & 3;
        vec2 offset = tap < 2 ? vec2(0.125f, 0.375f) : vec2(0.375f, -0.125f);
        if ((tap & 1) != 0) offset = -offset;
        bool sloped = i == 0 && !single;
        vec2 slope = i == 0 ? s * 0.5f : (i > 4 ? level * 2.0f : level);
        vec4 found = texture_grad(array, i == 0 ? snapped : vec3(uv.xy + offset * s, uv.z), sloped ? du : vec2(slope.x, 0.0f), sloped ? dv : vec2(0.0f, slope.y));
        if (i == 0) nearest = found; else if (i > 4) upper += found; else lower += found;
    }
    return blend > 0.0f ? mix(nearest, mix(lower, upper, portion) * 0.25f, blend) : nearest;
    #else
    vec4 nearest = single ? texture_lod(array, snapped, 0.0f) : texture_grad(array, snapped, du, dv);
    if (!uUseRGSS) return nearest;
    float texel = min(s.x, s.y);
    float blend = smoothstep(1.0f, 2.0f, max(t.x, t.y) / texel);
    if (blend <= 0.0f) return nearest;
    float lod = single ? 0.0f : max(0.0f, log2(sqrt(length(du) * length(dv)) / texel));
    vec4 rgss = texture_lod(array, vec3(uv.xy + vec2(0.125f, 0.375f) * s, uv.z), lod)
        + texture_lod(array, vec3(uv.xy + vec2(-0.125f, -0.375f) * s, uv.z), lod)
        + texture_lod(array, vec3(uv.xy + vec2(0.375f, -0.125f) * s, uv.z), lod)
        + texture_lod(array, vec3(uv.xy + vec2(-0.375f, 0.125f) * s, uv.z), lod);
    return mix(nearest, rgss * 0.25f, blend);
    #endif
}
#endif

// the texel as its surface shows it: an opaque one ignores the alpha (TextureSurface)
lowp vec4 texture_surface(uint handle, vec4 texel) {
    return (handle & TEXTURE_OPAQUE) == TEXTURE_OPAQUE ? vec4(texel.rgb, 1.0f) : texel;
}

void applyDefaults() {
    foutColor = vec4(1.0f);
}

#endif
