package com.example.render.gl

import com.example.model.EffectType
import com.example.model.GLTransitionType

/**
 * Every GLSL program the app can run.
 *
 * Preview ([com.example.render.preview.GradedVideoView]) and export
 * ([com.example.render.export.Compositor]) compile from these same strings, so a grade or an
 * effect cannot look different in the two paths. The paused composite
 * ([com.example.engine.GpuPreviewCompositor]) uses them too, which is why they are `const` and
 * dependency-free.
 *
 * Shader sources are OpenGL ES 2.0 (`#version` omitted) because `minSdk` is 24 and the OES path
 * needs `GL_OES_EGL_image_external`; ES 3.0 features would exclude devices we still support.
 */
object ShaderLib {

    const val QUAD_VERTEX: String = """
        attribute vec2 aPos;
        attribute vec2 aUv;
        varying vec2 vUv;
        void main() {
            vUv = aUv;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """

    /** Vertex stage for sampling an external OES texture (decoder output). */
    const val OES_VERTEX: String = """
        attribute vec2 aPos;
        attribute vec2 aUv;
        varying vec2 vUv;
        uniform mat4 uTexMatrix;
        void main() {
            vUv = (uTexMatrix * vec4(aUv, 0.0, 1.0)).xy;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """

    const val SIMPLE_BLIT_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uTex;
        void main() {
            gl_FragColor = texture2D(uTex, vUv);
        }
    """

    /** Blit an OES decoder frame to a 2D target, applying alpha and a straight crop window. */
    const val OES_BLIT_FRAGMENT: String = """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;
        varying vec2 vUv;
        uniform samplerExternalOES uTex;
        void main() {
            gl_FragColor = texture2D(uTex, vUv);
        }
    """

    /** Draws a texture with a global alpha, premultiplying so one blend mode works for every layer. */
    const val DRAW_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uTex;
        uniform float uAlpha;
        uniform float uCornerRadius;
        uniform vec4 uCropRect;
        uniform vec2 uQuadSize;
        float roundedAlpha() {
            if (uCornerRadius <= 0.001) return 1.0;
            vec2 span = max(uCropRect.zw - uCropRect.xy, vec2(0.001));
            vec2 local = (vUv - uCropRect.xy) / span;
            vec2 halfSz = max(uQuadSize * 0.5, vec2(1.0));
            vec2 p = abs(local - 0.5) * uQuadSize;
            float r = min(uCornerRadius * min(uQuadSize.x, uQuadSize.y), min(halfSz.x, halfSz.y));
            vec2 q = p - (halfSz - vec2(r));
            float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
            return 1.0 - smoothstep(-1.0, 1.0, dist);
        }
        void main() {
            vec4 c = texture2D(uTex, vUv);
            float a = c.a * uAlpha * roundedAlpha();
            gl_FragColor = vec4(c.rgb * a, a);
        }
    """

    /** Draws an already-premultiplied RGBA FBO texture without double-multiplying alpha. */
    const val PREMULTIPLIED_DRAW_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uTex;
        uniform float uAlpha;
        uniform float uCornerRadius;
        uniform vec4 uCropRect;
        uniform vec2 uQuadSize;
        float roundedAlpha() {
            if (uCornerRadius <= 0.001) return 1.0;
            vec2 span = max(uCropRect.zw - uCropRect.xy, vec2(0.001));
            vec2 local = (vUv - uCropRect.xy) / span;
            vec2 halfSz = max(uQuadSize * 0.5, vec2(1.0));
            vec2 p = abs(local - 0.5) * uQuadSize;
            float r = min(uCornerRadius * min(uQuadSize.x, uQuadSize.y), min(halfSz.x, halfSz.y));
            vec2 q = p - (halfSz - vec2(r));
            float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
            return 1.0 - smoothstep(-1.0, 1.0, dist);
        }
        void main() {
            gl_FragColor = texture2D(uTex, vUv) * (uAlpha * roundedAlpha());
        }
    """

    /** OES variant of [DRAW_FRAGMENT]. */
    const val OES_DRAW_FRAGMENT: String = """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;
        varying vec2 vUv;
        uniform samplerExternalOES uTex;
        uniform float uAlpha;
        uniform float uCornerRadius;
        uniform vec4 uCropRect;
        uniform vec2 uQuadSize;
        float roundedAlpha() {
            if (uCornerRadius <= 0.001) return 1.0;
            vec2 span = max(uCropRect.zw - uCropRect.xy, vec2(0.001));
            vec2 local = (vUv - uCropRect.xy) / span;
            vec2 halfSz = max(uQuadSize * 0.5, vec2(1.0));
            vec2 p = abs(local - 0.5) * uQuadSize;
            float r = min(uCornerRadius * min(uQuadSize.x, uQuadSize.y), min(halfSz.x, halfSz.y));
            vec2 q = p - (halfSz - vec2(r));
            float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
            return 1.0 - smoothstep(-1.0, 1.0, dist);
        }
        void main() {
            vec4 c = texture2D(uTex, vUv);
            float a = c.a * uAlpha * roundedAlpha();
            gl_FragColor = vec4(c.rgb * a, a);
        }
    """

    const val ALPHA_CUTOUT_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uTex;
        uniform sampler2D uMatteTex;
        void main() {
            vec4 c = texture2D(uTex, vUv);
            float m = texture2D(uMatteTex, vUv).a;
            gl_FragColor = vec4(c.rgb * m, c.a * m);
        }
    """

    const val ISOLATE_MASK_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uOrigTex;
        uniform sampler2D uFxTex;
        uniform sampler2D uMatteTex;
        void main() {
            vec4 o = texture2D(uOrigTex, vUv);
            vec4 f = texture2D(uFxTex, vUv);
            float m = texture2D(uMatteTex, vUv).a;
            gl_FragColor = mix(o, f, m);
        }
    """

    /** Track matte shader supporting Alpha, Inverted Alpha, Luma, and Inverted Luma modes. */
    const val MATTE_COMPOSITE_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uTex;
        uniform sampler2D uMatteTex;
        uniform int uMatteMode;
        void main() {
            vec4 c = texture2D(uTex, vUv);
            vec4 mc = texture2D(uMatteTex, vUv);
            float luma = dot(mc.rgb, vec3(0.2126, 0.7152, 0.0722));
            float m = mc.a;
            if (uMatteMode == 1) m = 1.0 - mc.a;
            else if (uMatteMode == 2) m = luma;
            else if (uMatteMode == 3) m = 1.0 - luma;
            gl_FragColor = vec4(c.rgb * m, c.a * m);
        }
    """

    /** Blend mode compositor (Normal, Screen, Multiply, Add, Overlay, Difference, Soft Light). */
    const val BLEND_COMPOSITE_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uBaseTex;
        uniform sampler2D uTopTex;
        uniform int uBlendMode;
        uniform float uOpacity;

        float blendCh(float b, float t, int mode) {
            if (mode == 1) return 1.0 - (1.0 - b) * (1.0 - t);
            if (mode == 2) return b * t;
            if (mode == 3) return min(1.0, b + t);
            if (mode == 4) return b < 0.5 ? (2.0 * b * t) : (1.0 - 2.0 * (1.0 - b) * (1.0 - t));
            if (mode == 5) return abs(b - t);
            if (mode == 6) {
                if (t <= 0.5) return b - (1.0 - 2.0 * t) * b * (1.0 - b);
                float d = b <= 0.25 ? ((16.0 * b - 12.0) * b + 4.0) * b : sqrt(max(b, 0.0));
                return b + (2.0 * t - 1.0) * (d - b);
            }
            return t;
        }

        void main() {
            vec4 dst = texture2D(uBaseTex, vUv);
            vec4 src = texture2D(uTopTex, vUv) * uOpacity;
            float sa = clamp(src.a, 0.0, 1.0);
            float da = clamp(dst.a, 0.0, 1.0);
            if (sa <= 0.001) {
                gl_FragColor = dst;
                return;
            }
            vec3 srgb = clamp(src.rgb / max(sa, 0.001), 0.0, 1.0);
            vec3 drgb = da > 0.001 ? clamp(dst.rgb / max(da, 0.001), 0.0, 1.0) : vec3(0.0);
            vec3 blended = vec3(
                blendCh(drgb.r, srgb.r, uBlendMode),
                blendCh(drgb.g, srgb.g, uBlendMode),
                blendCh(drgb.b, srgb.b, uBlendMode)
            );
            vec3 outRgb = mix(drgb, blended, da) * sa * da + srgb * sa * (1.0 - da) + dst.rgb * (1.0 - sa);
            float outA = sa + da * (1.0 - sa);
            gl_FragColor = vec4(clamp(outRgb, 0.0, 1.0), clamp(outA, 0.0, 1.0));
        }
    """

    const val COLOR_GRADE_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uTex;
        uniform vec3 uLift;
        uniform vec3 uGamma;
        uniform vec3 uGain;
        uniform vec3 uOffset;
        uniform float uContrast;
        uniform float uPivot;
        uniform float uSat;
        uniform float uTemp;
        uniform float uTint;
        uniform float uExposure;
        uniform float uShadows;
        uniform float uHighlights;
        uniform float uColorBoost;
        uniform float uHslEnabled;
        uniform vec3 uHsl[8];

        vec3 rgb2hsv(vec3 c) {
            vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
            vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
            vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));
            float d = q.x - min(q.w, q.y);
            float e = 1.0e-6;
            return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
        }

        vec3 hsv2rgb(vec3 c) {
            vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
            vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
            return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
        }

        float hueBandWeight(float hDeg, float centerDeg, float halfWidthDeg) {
            float d = abs(hDeg - centerDeg);
            d = min(d, 360.0 - d);
            float t = clamp(d / halfWidthDeg, 0.0, 1.0);
            return 0.5 * (1.0 + cos(3.14159265 * t));
        }

        void main() {
            vec4 src = texture2D(uTex, vUv);
            vec3 c = src.rgb;

            // Lift / Gain / Offset / Gamma
            vec3 gainV = max(vec3(0.05), 1.0 + uGain);
            c = c * gainV + uLift * (1.0 - c) + uOffset;
            vec3 gammaExp = clamp(1.0 - uGamma * 0.65, 0.25, 2.5);
            c = pow(max(clamp(c, 0.0, 1.0), vec3(0.0001)), gammaExp);

            // Exposure (stops)
            if (abs(uExposure) > 0.0005) {
                c *= pow(2.0, uExposure * 1.5);
            }

            // Temp & Tint
            c.r += uTemp * 0.14 - uTint * 0.06;
            c.g += uTint * 0.12;
            c.b -= uTemp * 0.14 + uTint * 0.06;

            // Contrast around pivot
            c = (c - uPivot) * uContrast + uPivot;

            // Shadows & Highlights recovery
            c = clamp(c, 0.0, 1.0);
            float lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
            float shadW = clamp(1.0 - lum * 2.0, 0.0, 1.0);
            float hiW = clamp((lum - 0.5) * 2.0, 0.0, 1.0);
            c = clamp(c + (uShadows * shadW + uHighlights * hiW) * 0.35, 0.0, 1.0);

            // Saturation + Vibrance ColorBoost
            lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
            float satAmt = uSat + uColorBoost * (1.0 - abs(max(max(c.r, c.g), c.b) - min(min(c.r, c.g), c.b)));
            c = clamp(mix(vec3(lum), c, clamp(satAmt, 0.0, 2.5)), 0.0, 1.0);

            // 8-channel selective HSL targeting (Red/Orange/Yellow/Green/Cyan/Blue/Purple/Magenta)
            if (uHslEnabled > 0.5) {
                vec3 hsv = rgb2hsv(clamp(c, 0.0, 1.0));
                float satMask = smoothstep(0.03, 0.18, hsv.y);
                if (satMask > 0.001) {
                    float hDeg = hsv.x * 360.0;
                    float dH = 0.0;
                    float dS = 0.0;
                    float dV = 0.0;
                    float w0 = hueBandWeight(hDeg, 0.0, 35.0);
                    float w1 = hueBandWeight(hDeg, 30.0, 30.0);
                    float w2 = hueBandWeight(hDeg, 60.0, 42.0);
                    float w3 = hueBandWeight(hDeg, 120.0, 55.0);
                    float w4 = hueBandWeight(hDeg, 180.0, 48.0);
                    float w5 = hueBandWeight(hDeg, 225.0, 48.0);
                    float w6 = hueBandWeight(hDeg, 275.0, 48.0);
                    float w7 = hueBandWeight(hDeg, 320.0, 42.0);
                    vec3 acc = uHsl[0] * w0 + uHsl[1] * w1 + uHsl[2] * w2 + uHsl[3] * w3
                        + uHsl[4] * w4 + uHsl[5] * w5 + uHsl[6] * w6 + uHsl[7] * w7;
                    dH = acc.x * 0.12;
                    dS = acc.y;
                    dV = acc.z * 0.45;
                    hsv.x = fract(hsv.x + dH * satMask + 1.0);
                    hsv.y = clamp(hsv.y * (1.0 + dS * satMask), 0.0, 1.0);
                    hsv.z = clamp(hsv.z + dV * satMask * (0.25 + 0.75 * hsv.z), 0.0, 1.0);
                    c = hsv2rgb(hsv);
                }
            }

            gl_FragColor = vec4(clamp(c, 0.0, 1.0), src.a);
        }
    """

    const val VISUAL_FX_FRAGMENT: String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uTex;
        uniform int uFxType;
        uniform vec3 uParams;
        uniform vec3 uKeyColor;
        uniform vec2 uTexel;
        uniform float uTimeSec;
        uniform float uAngleRad;

        float rand2(vec2 co) {
            return fract(sin(dot(co.xy, vec2(12.9898, 78.233)) + uTimeSec * 19.3) * 43758.5453);
        }

        void main() {
            vec4 base = texture2D(uTex, vUv);
            float p1 = uParams.x;
            float p2 = uParams.y;
            float p3 = uParams.z;

            if (uFxType == 1) {
                // CHROMA_KEY with tolerance & edge spill suppression
                float tol = mix(0.06, 0.62, p2);
                float soft = mix(0.04, 0.25, p1);
                float dist = distance(base.rgb, uKeyColor);
                float alpha = smoothstep(tol, tol + soft, dist);
                vec3 rgb = base.rgb;
                if (p3 > 0.01) {
                    float keyDom = max(uKeyColor.g - max(uKeyColor.r, uKeyColor.b), 0.0);
                    if (keyDom > 0.05) {
                        float maxRB = max(rgb.r, rgb.b);
                        rgb.g = mix(rgb.g, min(rgb.g, maxRB), p3 * 0.85);
                    } else {
                        float avg = (rgb.r + rgb.g + rgb.b) * 0.3333;
                        rgb = mix(rgb, mix(rgb, vec3(avg), 0.45), p3 * (1.0 - alpha));
                    }
                }
                float finalA = base.a * mix(1.0, alpha, clamp(p1 * 1.15, 0.0, 1.0));
                gl_FragColor = vec4(rgb * finalA, finalA);
                return;
            }

            if (uFxType == 2) {
                // DRIFT_BLUR (2) — resolution-independent Gaussian blur so 1080p/4K matches preview
                float rad = p1 * mix(2.2, 10.0, p2);
                vec2 stepOff = max(uTexel, vec2(0.0014)) * rad;
                vec4 sum = base * 0.227;
                sum += texture2D(uTex, clamp(vUv + stepOff * 1.38, 0.0, 1.0)) * 0.194;
                sum += texture2D(uTex, clamp(vUv - stepOff * 1.38, 0.0, 1.0)) * 0.194;
                sum += texture2D(uTex, clamp(vUv + vec2(stepOff.x, -stepOff.y) * 2.3, 0.0, 1.0)) * 0.121;
                sum += texture2D(uTex, clamp(vUv - vec2(stepOff.x, -stepOff.y) * 2.3, 0.0, 1.0)) * 0.121;
                sum += texture2D(uTex, clamp(vUv + vec2(0.0, stepOff.y * 3.1), 0.0, 1.0)) * 0.071;
                sum += texture2D(uTex, clamp(vUv - vec2(0.0, stepOff.y * 3.1), 0.0, 1.0)) * 0.071;
                gl_FragColor = mix(base, sum, p3 * 0.4 + 0.6);
                return;
            }

            if (uFxType == 3) {
                // CINEMA_DOF (3) — Optical Depth of Field with highlight-weighted 12-tap bokeh disc
                // p1 = Aperture (CoC blur radius), p2 = Focus Depth/Size, p3 = Mode (0 = Radial Portrait, 1 = Tilt-Shift Plane)
                vec2 centered = vUv - vec2(0.5);
                float radialD = length(centered) * 1.4142;
                float tiltD = abs(centered.y) * 2.0;
                float dofDist = mix(radialD, tiltD, clamp(p3, 0.0, 1.0));
                float focusBand = mix(0.14, 0.62, p2);
                float coc = smoothstep(focusBand * 0.62, focusBand + 0.34, dofDist);
                float amount = coc * clamp(p1, 0.0, 1.0);
                if (amount <= 0.004) {
                    gl_FragColor = base;
                    return;
                }
                vec2 discR = max(uTexel, vec2(0.0014)) * (1.8 + p1 * 13.5) * coc;
                vec3 acc = base.rgb;
                float wSum = 1.0;
                float alphaAcc = base.a;
                // 12-tap golden-angle Poisson/bokeh ring distribution with soft specular weighting
                for (int i = 0; i < 12; i++) {
                    float fi = float(i);
                    float ang = fi * 2.3999632;
                    float rNorm = sqrt((fi + 0.5) / 12.0);
                    vec2 off = vec2(cos(ang), sin(ang)) * (discR * rNorm);
                    vec4 s = texture2D(uTex, clamp(vUv + off, 0.0, 1.0));
                    float lum = dot(s.rgb, vec3(0.299, 0.587, 0.114));
                    float bokehW = 1.0 + smoothstep(0.62, 1.0, lum) * (1.6 * p1);
                    acc += s.rgb * bokehW;
                    alphaAcc += s.a * bokehW;
                    wSum += bokehW;
                }
                vec4 bokeh = vec4(acc / wSum, alphaAcc / wSum);
                gl_FragColor = mix(base, bokeh, clamp(amount * 1.15, 0.0, 1.0));
                return;
            }

            if (uFxType == 4) {
                // GLOW — 8-tap wide bloom scaled for resolution parity between preview and 1080p/4K export
                vec2 off = max(uTexel, vec2(0.0018)) * mix(3.5, 11.0, p1);
                vec4 b = (texture2D(uTex, clamp(vUv + vec2(off.x, 0.0), 0.0, 1.0)) +
                          texture2D(uTex, clamp(vUv - vec2(off.x, 0.0), 0.0, 1.0)) +
                          texture2D(uTex, clamp(vUv + vec2(0.0, off.y), 0.0, 1.0)) +
                          texture2D(uTex, clamp(vUv - vec2(0.0, off.y), 0.0, 1.0)) +
                          texture2D(uTex, clamp(vUv + vec2(off.x, off.y) * 0.72, 0.0, 1.0)) +
                          texture2D(uTex, clamp(vUv - vec2(off.x, off.y) * 0.72, 0.0, 1.0)) +
                          texture2D(uTex, clamp(vUv + vec2(off.x, -off.y) * 0.72, 0.0, 1.0)) +
                          texture2D(uTex, clamp(vUv + vec2(-off.x, off.y) * 0.72, 0.0, 1.0))) * 0.125;
                float lum = dot(b.rgb, vec3(0.299, 0.587, 0.114));
                float thresh = mix(0.18, 0.78, p2);
                float bloom = smoothstep(thresh, 1.0, lum) * p1 * 1.45;
                vec3 warm = mix(vec3(1.0), vec3(1.12, 0.96, 0.78), p3);
                gl_FragColor = vec4(clamp(base.rgb + b.rgb * warm * bloom, 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 5) {
                // VIGNETTE
                float d = length(vUv - 0.5) * 1.414;
                float mid = mix(0.25, 0.85, p2);
                float fth = mix(0.12, 0.65, p3);
                float vig = 1.0 - smoothstep(mid, mid + fth, d) * p1 * 0.92;
                gl_FragColor = vec4(base.rgb * vig, base.a);
                return;
            }

            if (uFxType == 6) {
                // FILM_GRAIN
                vec2 grainPx = max(uTexel, vec2(0.0009)) * (1.0 + p2 * 3.0);
                vec2 cell = floor(vUv / grainPx);
                float n = (rand2(cell) - 0.5) * p1 * 0.30;
                float lum = dot(base.rgb, vec3(0.299, 0.587, 0.114));
                float w = mix(1.0, 1.0 - lum * 0.68, p3);
                gl_FragColor = vec4(clamp(base.rgb + vec3(n * w), 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 7) {
                // CHROMATIC
                float ang = p2 * 6.28318;
                float d = length(vUv - 0.5);
                float edge = mix(1.0, d * 2.0, p3);
                vec2 shift = vec2(cos(ang), sin(ang)) * max(uTexel, vec2(0.0012)) * (p1 * 18.0 * edge);
                float r = texture2D(uTex, clamp(vUv + shift, 0.0, 1.0)).r;
                float b = texture2D(uTex, clamp(vUv - shift, 0.0, 1.0)).b;
                gl_FragColor = vec4(r, base.g, b, base.a);
                return;
            }

            if (uFxType == 8) {
                // SHARPEN
                vec2 off = uTexel * (1.0 + p2 * 1.8);
                vec3 nb = (texture2D(uTex, clamp(vUv + vec2(off.x, 0.0), 0.0, 1.0)).rgb +
                           texture2D(uTex, clamp(vUv - vec2(off.x, 0.0), 0.0, 1.0)).rgb +
                           texture2D(uTex, clamp(vUv + vec2(0.0, off.y), 0.0, 1.0)).rgb +
                           texture2D(uTex, clamp(vUv - vec2(0.0, off.y), 0.0, 1.0)).rgb) * 0.25;
                vec3 diff = base.rgb - nb;
                float edgeMag = max(abs(diff.r), max(abs(diff.g), abs(diff.b)));
                float thr = p3 * 0.14;
                float gate = smoothstep(thr * 0.5, thr + 0.015, edgeMag);
                gl_FragColor = vec4(clamp(base.rgb + diff * (p1 * 2.4 * gate), 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 9) {
                // GLITCH_VHS
                float band = floor(vUv.y * mix(16.0, 64.0, p2));
                float n = rand2(vec2(band, floor(uTimeSec * 14.0))) - 0.5;
                float tear = step(1.0 - p1 * 0.65, abs(n) * 2.0) * n * 0.08 * p1;
                vec2 guv = vec2(clamp(vUv.x + tear, 0.0, 1.0), vUv.y);
                float split = max(uTexel.x, 0.0012) * (p1 * 14.0 + abs(tear) * 110.0);
                float r = texture2D(uTex, clamp(guv + vec2(split, 0.0), 0.0, 1.0)).r;
                float g = texture2D(uTex, guv).g;
                float b = texture2D(uTex, clamp(guv - vec2(split, 0.0), 0.0, 1.0)).b;
                float scan = 1.0 - sin(vUv.y * 280.0) * 0.10 * p2;
                gl_FragColor = vec4(vec3(r, g, b) * scan, base.a);
                return;
            }

            if (uFxType == 10) {
                // RADIAL_BLUR
                vec2 dir = vUv - 0.5;
                float strength = p1 * 0.16 * smoothstep(p2 * 0.35, 0.8, length(dir));
                vec4 acc = vec4(0.0);
                for (int i = 0; i < 6; i++) {
                    float f = float(i) / 5.0;
                    acc += texture2D(uTex, clamp(vUv - dir * strength * f, 0.0, 1.0));
                }
                gl_FragColor = acc / 6.0;
                return;
            }

            if (uFxType == 11) {
                // PIXELATE with optional mosaic grid lines (p2) and mix (p3)
                float blocks = mix(128.0, 14.0, p1);
                vec2 cellUv = fract(vUv * blocks);
                vec2 grid = floor(vUv * blocks) / blocks;
                vec4 pix = texture2D(uTex, clamp(grid, 0.0, 1.0));
                if (p2 > 0.15) {
                    float line = step(0.92, max(cellUv.x, cellUv.y)) * (p2 * 0.35);
                    pix.rgb *= (1.0 - line);
                }
                gl_FragColor = mix(base, pix, clamp(p3 + 0.35, 0.0, 1.0));
                return;
            }

            if (uFxType == 12) {
                // MIRROR_FLIP
                vec2 mUv = vUv;
                if (p2 < 0.5) {
                    mUv.x = vUv.x < 0.5 ? vUv.x : (1.0 - vUv.x);
                } else {
                    mUv.x = 1.0 - vUv.x;
                }
                if (p3 > 0.5) mUv.y = 1.0 - mUv.y;
                gl_FragColor = mix(base, texture2D(uTex, mUv), p1);
                return;
            }

            if (uFxType == 13) {
                // POSTERIZE with comic ink edge detection (p2) and vibrance boost (p3)
                float levels = mix(14.0, 3.0, p1);
                vec3 post = floor(base.rgb * levels + 0.5) / levels;
                float lum = dot(post, vec3(0.299, 0.587, 0.114));
                post = clamp(mix(vec3(lum), post, 1.0 + p3 * 0.85), 0.0, 1.0);
                if (p2 > 0.12) {
                    vec2 eOff = max(uTexel, vec2(0.0014));
                    float gx = abs(dot(texture2D(uTex, clamp(vUv + vec2(eOff.x, 0.0), 0.0, 1.0)).rgb -
                                       texture2D(uTex, clamp(vUv - vec2(eOff.x, 0.0), 0.0, 1.0)).rgb, vec3(0.333)));
                    float gy = abs(dot(texture2D(uTex, clamp(vUv + vec2(0.0, eOff.y), 0.0, 1.0)).rgb -
                                       texture2D(uTex, clamp(vUv - vec2(0.0, eOff.y), 0.0, 1.0)).rgb, vec3(0.333)));
                    float edge = smoothstep(0.08, 0.24, gx + gy);
                    post = mix(post, vec3(0.04, 0.04, 0.06), edge * clamp(p2 * 1.15, 0.0, 1.0));
                }
                gl_FragColor = vec4(clamp(post, 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 14) {
                // MOTION_BLUR (directional velocity blur)
                float ang = p2 * 6.2831853;
                vec2 dir = vec2(cos(ang), sin(ang)) * max(uTexel, vec2(0.0014)) * (p1 * 22.0);
                vec4 acc = base;
                for (int i = 1; i <= 4; i++) {
                    float fi = float(i) * 0.25;
                    acc += texture2D(uTex, clamp(vUv + dir * fi, 0.0, 1.0));
                    acc += texture2D(uTex, clamp(vUv - dir * fi, 0.0, 1.0));
                }
                gl_FragColor = mix(base, acc / 9.0, clamp(p3 * 0.65 + 0.35, 0.0, 1.0));
                return;
            }

            if (uFxType == 15) {
                // ECHO_TRAIL (temporal ghost copies along drift vector)
                float spread = (0.008 + p2 * 0.055) * p1;
                vec2 stepV = vec2(cos(uTimeSec * 0.7), sin(uTimeSec * 0.5)) * spread;
                vec4 acc = base;
                float wSum = 1.0;
                float decay = mix(0.25, 0.82, p1);
                float w = 1.0;
                int echoes = 2 + int(floor(p3 * 3.0 + 0.5));
                for (int i = 1; i <= 5; i++) {
                    if (i > echoes) break;
                    w *= decay;
                    acc += texture2D(uTex, clamp(vUv - stepV * float(i), 0.0, 1.0)) * w;
                    wSum += w;
                }
                gl_FragColor = vec4(clamp((acc / wSum).rgb, 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 16) {
                // LIGHT_RAYS (volumetric god rays from adjustable origin)
                vec2 origin = vec2(p2, p3);
                vec2 delta = (vUv - origin) * (0.04 + p1 * 0.14);
                vec2 coord = vUv;
                vec3 ray = vec3(0.0);
                float illum = 1.0;
                for (int i = 0; i < 8; i++) {
                    coord -= delta * 0.12;
                    vec3 s = texture2D(uTex, clamp(coord, 0.0, 1.0)).rgb;
                    float lum = dot(s, vec3(0.299, 0.587, 0.114));
                    ray += s * smoothstep(0.35, 0.95, lum) * illum * 0.22;
                    illum *= 0.88;
                }
                gl_FragColor = vec4(clamp(base.rgb + ray * (p1 * 1.4), 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 17) {
                // LENS_FLARE (anamorphic horizontal streak + optical core)
                vec2 origin = vec2(clamp(p3, 0.05, 0.95), 0.36);
                vec2 d = vUv - origin;
                float core = exp(-dot(d, d) * 18.0);
                float streak = exp(-abs(d.y) * 34.0) * exp(-abs(d.x) * 2.2);
                vec3 warm = mix(vec3(0.62, 0.86, 1.0), vec3(1.0, 0.78, 0.48), p2);
                vec3 flare = (warm * (streak * 0.9 + core * 1.15)) * (p1 * 1.1);
                gl_FragColor = vec4(clamp(base.rgb + flare, 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 18) {
                // DISPLACEMENT (wave & luma warp)
                float freq = mix(6.0, 36.0, p2);
                float phase = uTimeSec * (0.8 + p3 * 5.0);
                float lum = dot(base.rgb, vec3(0.299, 0.587, 0.114));
                vec2 off = vec2(
                    sin(vUv.y * freq + phase) * 0.025,
                    cos(vUv.x * freq - phase * 0.8) * 0.025
                ) * p1 * (0.5 + lum);
                gl_FragColor = texture2D(uTex, clamp(vUv + off, 0.0, 1.0));
                return;
            }

            if (uFxType == 19) {
                // HALATION (red-orange highlight bloom + Kodak print curve + grain)
                vec2 off = max(uTexel, vec2(0.002)) * (3.0 + p1 * 8.0);
                vec3 b = (texture2D(uTex, clamp(vUv + vec2(off.x, 0.0), 0.0, 1.0)).rgb +
                          texture2D(uTex, clamp(vUv - vec2(off.x, 0.0), 0.0, 1.0)).rgb +
                          texture2D(uTex, clamp(vUv + vec2(0.0, off.y), 0.0, 1.0)).rgb +
                          texture2D(uTex, clamp(vUv - vec2(0.0, off.y), 0.0, 1.0)).rgb) * 0.25;
                float lum = dot(b, vec3(0.299, 0.587, 0.114));
                vec3 halo = vec3(1.0, 0.34, 0.12) * smoothstep(0.52, 0.96, lum) * p1 * 0.95;
                vec3 col = clamp(base.rgb + halo, 0.0, 1.0);
                // S-curve film print emulation
                vec3 sCurve = col * col * (3.0 - 2.0 * col);
                col = mix(col, sCurve, p2 * 0.72);
                float g = (rand2(floor(vUv / max(uTexel, vec2(0.001)))) - 0.5) * p3 * 0.18;
                gl_FragColor = vec4(clamp(col + vec3(g), 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 20) {
                // CAMERA_SHAKE (UV offset + slight auto-zoom border protection)
                float t = uTimeSec * (1.2 + p2 * 12.0);
                vec2 shake = vec2(
                    sin(t * 1.17 + 0.3) * 0.6 + sin(t * 3.1) * 0.4,
                    cos(t * 0.93 + 1.2) * 0.6 + sin(t * 2.7) * 0.4
                ) * (p1 * 0.032);
                float zoom = 1.0 + p1 * 0.085;
                vec2 cUv = (vUv - 0.5) / zoom + 0.5 + shake;
                float roll = sin(t * 0.8 + 2.0) * p3 * 0.055;
                float cr = cos(roll);
                float sr = sin(roll);
                vec2 d = cUv - 0.5;
                cUv = vec2(d.x * cr - d.y * sr, d.x * sr + d.y * cr) + 0.5;
                gl_FragColor = texture2D(uTex, clamp(cUv, 0.0, 1.0));
                return;
            }

            if (uFxType == 21) {
                // LIGHT_WRAP (bleeds soft warm/cool edge glow inside cutout alpha rim)
                vec2 r = max(uTexel, vec2(0.002)) * (2.0 + p2 * 10.0);
                float a0 = base.a;
                float aAvg = (texture2D(uTex, clamp(vUv + vec2(r.x, 0.0), 0.0, 1.0)).a +
                              texture2D(uTex, clamp(vUv - vec2(r.x, 0.0), 0.0, 1.0)).a +
                              texture2D(uTex, clamp(vUv + vec2(0.0, r.y), 0.0, 1.0)).a +
                              texture2D(uTex, clamp(vUv - vec2(0.0, r.y), 0.0, 1.0)).a) * 0.25;
                float rim = clamp(a0 - aAvg + (1.0 - smoothstep(0.15, 0.85, a0)) * a0, 0.0, 1.0);
                vec3 wrapTint = mix(vec3(0.85, 0.94, 1.0), vec3(1.0, 0.86, 0.68), p3);
                gl_FragColor = vec4(clamp(base.rgb + wrapTint * rim * p1 * 0.95, 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 22) {
                // EDGE_COLOR_MATCH (matches shadows/highlights tint along edge & plate bias)
                float lum = dot(base.rgb, vec3(0.2126, 0.7152, 0.0722));
                vec3 targetTint = mix(vec3(0.45, 0.68, 0.98), vec3(1.0, 0.78, 0.52), p3);
                float biasMask = mix(1.0 - lum, lum, p2);
                vec3 matched = mix(base.rgb, base.rgb * targetTint * 1.18, p1 * 0.55 * biasMask);
                gl_FragColor = vec4(clamp(matched, 0.0, 1.0), base.a);
                return;
            }

            if (uFxType == 23) {
                // DROP_SHADOW: alpha-aware silhouette drop shadow (foreground over shadow)
                vec2 dir = vec2(cos(uAngleRad), sin(uAngleRad));
                vec2 off = dir * (p3 * 0.065);
                vec2 sc = vUv - off;
                float rad = mix(0.002, 0.032, p2);
                float shA = 0.0;
                float totalW = 0.0;
                float a0 = (sc.x >= 0.0 && sc.x <= 1.0 && sc.y >= 0.0 && sc.y <= 1.0)
                    ? texture2D(uTex, sc).a : 0.0;
                shA += a0 * 0.22;
                totalW += 0.22;
                for (int i = 0; i < 8; i++) {
                    float ang = float(i) * 0.78539816;
                    vec2 d1 = vec2(cos(ang), sin(ang)) * rad;
                    vec2 s1 = sc + d1;
                    float v1 = (s1.x >= 0.0 && s1.x <= 1.0 && s1.y >= 0.0 && s1.y <= 1.0)
                        ? texture2D(uTex, s1).a : 0.0;
                    shA += v1 * 0.065;
                    totalW += 0.065;
                    vec2 s2 = sc + d1 * 0.52;
                    float v2 = (s2.x >= 0.0 && s2.x <= 1.0 && s2.y >= 0.0 && s2.y <= 1.0)
                        ? texture2D(uTex, s2).a : 0.0;
                    shA += v2 * 0.0325;
                    totalW += 0.0325;
                }
                float shadowAlpha = clamp((shA / max(totalW, 0.001)) * p1 * 1.15, 0.0, 1.0);
                float outA = base.a + shadowAlpha * (1.0 - base.a);
                vec3 outRgb = outA > 0.001
                    ? (base.rgb * base.a + uKeyColor * shadowAlpha * (1.0 - base.a)) / outA
                    : vec3(0.0);
                gl_FragColor = vec4(clamp(outRgb, 0.0, 1.0), outA);
                return;
            }

            gl_FragColor = base;
        }
    """

    /** Single source of truth mapping [EffectType] to the `uFxType` shader code. */
    fun fxCode(type: EffectType): Int = when (type) {
        EffectType.CHROMA_KEY -> 1
        EffectType.DRIFT_BLUR -> 2
        EffectType.CINEMA_DOF -> 3
        EffectType.GLOW -> 4
        EffectType.VIGNETTE -> 5
        EffectType.FILM_GRAIN -> 6
        EffectType.CHROMATIC -> 7
        EffectType.SHARPEN -> 8
        EffectType.GLITCH_VHS -> 9
        EffectType.RADIAL_BLUR -> 10
        EffectType.PIXELATE -> 11
        EffectType.MIRROR_FLIP -> 12
        EffectType.POSTERIZE -> 13
        EffectType.MOTION_BLUR -> 14
        EffectType.ECHO_TRAIL -> 15
        EffectType.LIGHT_RAYS -> 16
        EffectType.LENS_FLARE -> 17
        EffectType.DISPLACEMENT -> 18
        EffectType.HALATION -> 19
        EffectType.CAMERA_SHAKE -> 20
        EffectType.LIGHT_WRAP -> 21
        EffectType.EDGE_COLOR_MATCH -> 22
        EffectType.DROP_SHADOW -> 23
        EffectType.ZOOM_DRIFT -> 0 // Handled geometrically in RenderMath.transformAt
        else -> 0 // Audio DSP effects handled in DspAudioEngine
    }

    /**
     * Wraps one [GLTransitionType.glslCode] snippet into a complete fragment program.
     *
     * The snippet is the model's single source of truth for transitions; the paused composite,
     * the export compositor and the preview all compile this same wrapper, so a "Fade" means the
     * same thing everywhere.
     */
    fun transitionFragment(type: GLTransitionType): String = """
        precision mediump float;
        varying vec2 vUv;
        uniform sampler2D uFromTex;
        uniform sampler2D uToTex;
        uniform float progress;
        uniform float smoothness;
        uniform vec2 direction;
        uniform float ratio;
        vec4 getFromColor(vec2 uv) {
            return texture2D(uFromTex, clamp(uv, 0.0, 1.0));
        }
        vec4 getToColor(vec2 uv) {
            return texture2D(uToTex, clamp(uv, 0.0, 1.0));
        }
        ${type.glslCode}
        void main() {
            gl_FragColor = transition(vUv);
        }
    """.trimIndent()

    /** Ensures [transitionFragment] is only ever fed a real transition. */
    fun requiresShaderTransition(type: GLTransitionType): Boolean = type != GLTransitionType.NONE
}
