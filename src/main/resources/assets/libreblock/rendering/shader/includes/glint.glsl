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
out vec3 finGlintPosition;

void glint_set(uint mode, uint texture, vec2 uv, vec3 position) {
    finGlint = mode & GLINT_MASK;
    finGlintTexture = uvec2(texture >> 27u, (texture >> 12u) & 0x7FFFu);
    finGlintUV = uv;
    finGlintPosition = position;
}

void glint_set(uint texture, vec2 uv, vec3 position) {
    glint_set(texture, texture, uv, position);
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

flat in uint finGlint;
flat in uvec2 finGlintTexture;
in vec2 finGlintUV;
in vec3 finGlintPosition;

// special foil: project the unposed position along the nearest cardinal direction (down, up, north, south, west, east)
vec2 glint_decal(vec3 position, vec3 normal, float factor) {
    vec3 p = position / factor;
    float best = -normal.y;
    vec2 uv = vec2(p.x, -p.z);
    if (normal.y > best) { best = normal.y; uv = vec2(p.x, p.z); }
    if (-normal.z > best) { best = -normal.z; uv = vec2(-p.x, -p.y); }
    if (normal.z > best) { best = normal.z; uv = vec2(p.x, -p.y); }
    if (-normal.x > best) { best = -normal.x; uv = vec2(-p.z, -p.y); }
    if (normal.x > best) { uv = vec2(p.z, -p.y); }
    return uv * 0.0078125f;
}

vec4 glint_fetch(vec2 texel, uint tex, vec2 uvEnd, vec2 size) {
    vec2 uv = (mod(texel, size) + 0.5f) / size * uvEnd;
    return getTexture(tex >> 27u, vec3(uv, texture_layer(tex)), 0u);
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
    vec4 top = mix(glint_fetch(base, tex, uvEnd, size), glint_fetch(base + vec2(1.0f, 0.0f), tex, uvEnd, size), f.x);
    vec4 bottom = mix(glint_fetch(base + vec2(0.0f, 1.0f), tex, uvEnd, size), glint_fetch(base + vec2(1.0f, 1.0f), tex, uvEnd, size), f.x);
    return mix(top, bottom, f.y);
}

// the glint source uv of the drawn texture: its atlas uv for an atlas sprite, else its own uv (table of GlintManager, static textures only)
vec2 glint_source() {
    if (uGlintTable >= uint(TEXTURE_UNITS)) return finGlintUV;
    if (any(greaterThanEqual(ivec2(finGlintTexture.yx), texture_size(uGlintTable)))) return finGlintUV;
    vec4 rect = texture_fetch(uGlintTable, ivec3(int(finGlintTexture.y), int(finGlintTexture.x), 0));
    return rect.xy + finGlintUV * rect.zw;
}

vec2 glint_uv() {
    vec2 uv = glint_source();
    if ((finGlint & GLINT_SPECIAL) != 0u) {
        #ifdef GLINT_GUI
        uv = glint_decal(finGlintPosition, vec3(0.0f, 0.0f, 1.0f), 0.5f);
        #else
        uv = glint_decal(finGlintPosition, normalize(cross(dFdx(finGlintPosition), dFdy(finGlintPosition))), 1.0f);
        #endif
    }
    mat4 matrix = (finGlint & GLINT_ARMOR) != 0u ? uGlintArmorMatrix : ((finGlint & GLINT_ENTITY) != 0u ? uGlintEntityMatrix : uGlintItemMatrix);
    return (matrix * vec4(uv, 0.0f, 1.0f)).xy;
}

void glint_alpha() {
    if (finGlint == 0u || (finGlint & GLINT_OVERLAY) != 0u) return;
    if (foutColor.a < 0.1f) discard;
    foutColor.a = max(foutColor.a, uGlintStrength);
}

void glint_apply() {
    if (finGlint == 0u || (finGlint & GLINT_OVERLAY) != 0u) return;
    vec3 g = uGlintStrength * glint_texel(glint_uv()).rgb;
    foutColor.rgb += g * g;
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
    vec4 texel = glint_texel(glint_uv());
    if (texel.a < 0.1f) return;
    vec3 src = glint_fade() * texel.rgb;
    foutColor.rgb += src * src;
}

// the separate glint pass (rule 7), drawn with the glint blending: source colour times source plus destination
void glint_pass() {
    vec4 texel = glint_texel(glint_uv()) * uColorModulator;
    if (texel.a < 0.1f) discard;
    foutColor = vec4(glint_fade() * texel.rgb, texel.a);
}
#endif

#endif
