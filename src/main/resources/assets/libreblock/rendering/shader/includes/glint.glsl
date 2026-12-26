/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

#ifndef INCLUDE_LIBREBLOCK_GLINT
#define INCLUDE_LIBREBLOCK_GLINT

// glint mode bits in the low bits of the texture id (see ItemGlint)
#define GLINT_STANDARD 1u
#define GLINT_SPECIAL 2u
#define GLINT_ENTITY 4u
#define GLINT_OVERLAY 8u
#define GLINT_ARMOR 16u
#define GLINT_MASK 31u

#ifdef SHADER_TYPE_VERTEX
flat out uint finGlint;
flat out uvec2 finGlintTexture;// array and layer of the texture the uv belongs to
out vec2 finGlintUV;
out vec2 finGlintSpecialUV;

void glint_set(uint mode, uint texture, vec2 uv, vec2 specialUV) {
    finGlint = mode & GLINT_MASK;
    finGlintTexture = uvec2(texture >> 27u, (texture >> 12u) & 0x7FFu);
    finGlintUV = uv;
    finGlintSpecialUV = specialUV;
}

void glint_set(uint texture, vec2 uv, vec2 specialUV) {
    glint_set(texture, texture, uv, specialUV);
}
#endif

#ifdef SHADER_TYPE_FRAGMENT
uniform mat4 uGlintItemMatrix;
uniform mat4 uGlintEntityMatrix;
uniform mat4 uGlintArmorMatrix;
uniform uint uGlintTexture;
uniform vec2 uGlintUVEnd;
uniform vec2 uGlintSize;
uniform uint uGlintArmorTexture;
uniform vec2 uGlintArmorUVEnd;
uniform vec2 uGlintArmorSize;
uniform float uGlintStrength;
uniform uint uGlintTable;
uniform vec4 uColorModulator;
#ifdef SINGLE_TEXTURE
uniform sampler2DArray uGlintItemSampler;
uniform sampler2DArray uGlintArmorSampler;
uniform sampler2DArray uGlintTableSampler;
#endif

flat in uint finGlint;
flat in uvec2 finGlintTexture;
in vec2 finGlintUV;
in vec2 finGlintSpecialUV;

vec4 glint_fetch(vec2 texel, bool armor, uint tex, vec2 uvEnd, vec2 size) {
    vec2 uv = (mod(texel, size) + 0.5f) / size * uvEnd;
    #ifdef SINGLE_TEXTURE
    if (armor) return texture_layer_lod(uGlintArmorSampler, tex, uv);
    return texture_layer_lod(uGlintItemSampler, tex, uv);
    #else
    return texture_lod(tex >> 27u, vec3(uv, texture_layer(tex)), 0.0f);
    #endif
}

// linear filtering with repeat wrapping
vec4 glint_texel(vec2 uv) {
    bool armor = (finGlint & GLINT_ARMOR) != 0u;
    uint tex = armor ? uGlintArmorTexture : uGlintTexture;
    vec2 uvEnd = armor ? uGlintArmorUVEnd : uGlintUVEnd;
    vec2 size = armor ? uGlintArmorSize : uGlintSize;
    vec2 position = uv * size - 0.5f;
    vec2 base = floor(position);
    vec2 f = position - base;
    vec4 texels[4];
    for (int i = 0; i < 4; i++) texels[i] = glint_fetch(base + vec2(float(i & 1), float(i >> 1)), armor, tex, uvEnd, size);
    return mix(mix(texels[0], texels[1], f.x), mix(texels[2], texels[3], f.x), f.y);
}

// the glint source uv of the drawn texture: its atlas uv for an atlas sprite, else its own uv (table of GlintManager, static textures only)
vec2 glint_source() {
    if (uGlintTable >= uint(TEXTURE_UNITS)) return finGlintUV;
    ivec2 index = ivec2(finGlintTexture.yx);
    #ifdef SINGLE_TEXTURE
    if (any(greaterThanEqual(index, textureSize(uGlintTableSampler, 0).xy))) return finGlintUV;
    vec4 rect = texelFetch(uGlintTableSampler, ivec3(index, 0), 0);
    #else
    if (any(greaterThanEqual(index, texture_size(uGlintTable)))) return finGlintUV;
    vec4 rect = texture_fetch(uGlintTable, ivec3(index, 0));
    #endif
    return rect.xy + finGlintUV * rect.zw;
}

vec2 glint_uv() {
    vec2 uv = (finGlint & GLINT_SPECIAL) != 0u ? finGlintSpecialUV : glint_source();
    mat4 matrix = (finGlint & GLINT_ARMOR) != 0u ? uGlintArmorMatrix : ((finGlint & GLINT_ENTITY) != 0u ? uGlintEntityMatrix : uGlintItemMatrix);
    return (matrix * vec4(uv, 0.0f, 1.0f)).xy;
}

// a special overlay is the second quad of an inline glint and blends with the same alpha as the first
void glint_alpha() {
    if (finGlint == 0u || (finGlint & (GLINT_SPECIAL | GLINT_OVERLAY)) == GLINT_OVERLAY) return;
    foutColor.a = max(foutColor.a, uGlintStrength);
}

void glint_apply(vec4 texel) {
    vec3 g = uGlintStrength * texel.rgb;
    foutColor.rgb += g * g;
}

void glint_apply() {
    if (finGlint == 0u || (finGlint & GLINT_OVERLAY) != 0u) return;
    glint_apply(glint_texel(glint_uv()));
}

// what fog leaves of the glint
float glint_fade() {
    float fog = 0.0f;
    #ifdef FOG
    if ((uFogFlags & FOG_ENABLE) != 0u) {
        fog = max(fog_environmental(), fog_render());
    }
    #endif
    return (1.0f - fog) * uGlintStrength;
}

void glint_overlay() {
    if ((finGlint & GLINT_OVERLAY) == 0u) return;
    vec4 texel = glint_texel(glint_uv()) * finTintColor;
    if (texel.a < 0.1f) return;
    vec3 src = glint_fade() * texel.rgb;
    foutColor.rgb += src * src;
}

// the separate glint pass, drawn with the glint blending: source colour times source plus destination
void glint_pass(vec4 sampleColor) {
    vec4 texel = sampleColor * uColorModulator;
    if (texel.a < 0.1f) discard;
    foutColor = vec4(glint_fade() * texel.rgb, texel.a);
}

#endif

#endif
