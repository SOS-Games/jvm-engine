package io.github.sosgames.engine.threed;

/**
 * Shared fragment snippet for a {@link DirectionalShadowMap}: normal-offset
 * bias plus a 3x3 PCF, comparing {@code sc.z - bias <= stored} and lit
 * outside the shadow frustum's [0,1] box. Games splice {@link #text()}
 * before their lighting code and supply the four uniforms it declares
 * (map, 0..1 bias matrix, bias vec3 of depth bias, normal offset, texel
 * uv size, and the enabled float). The text is pinned byte-for-byte by
 * test so an adopting game compiles the same source it spliced by hand.
 */
public final class ShadowGlsl {
    private ShadowGlsl() {
    }

    public static String text() {
        return TEXT;
    }

    private static final String TEXT = """
        uniform sampler2D u_shadowMap;
        uniform mat4 u_shadowMatrix;
        uniform vec3 u_shadowBias;
        uniform float u_shadowEnabled;
        float shadowFactor(vec3 n, vec3 worldPos) {
            if (u_shadowEnabled < 0.5) return 1.0;
            vec3 sp = worldPos + n * u_shadowBias.y;
            vec4 sc = u_shadowMatrix * vec4(sp, 1.0);
            vec2 uv = sc.xy;
            if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0 || sc.z < 0.0 || sc.z > 1.0) return 1.0;
            float lit = 0.0;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    float stored = texture(u_shadowMap, uv + vec2(float(dx), float(dy)) * u_shadowBias.z).x;
                    lit += (sc.z - u_shadowBias.x <= stored) ? 1.0 : 0.0;
                }
            }
            return lit / 9.0;
        }
        """;
}
