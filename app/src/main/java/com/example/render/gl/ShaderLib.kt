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

            if (uFxType == 2 || uFxType == 3) {
                // DRIFT_BLUR (2) or CINEMA_DOF (3) — resolution-independent kernel so 1080p/4K matches preview
                float rad = p1 * mix(2.2, 10.0, p2);
                vec2 stepOff = max(uTexel, vec2(0.0014)) * rad;
                vec4 sum = base * 0.227;
                sum += texture2D(uTex, clamp(vUv + stepOff * 1.38, 0.0, 1.0)) * 0.194;
                sum += texture2D(uTex, clamp(vUv - stepOff * 1.38, 0.0, 1.0)) * 0.194;
                sum += texture2D(uTex, clamp(vUv + vec2(stepOff.x, -stepOff.y) * 2.3, 0.0, 1.0)) * 0.121;
                sum += texture2D(uTex, clamp(vUv - vec2(stepOff.x, -stepOff.y) * 2.3, 0.0, 1.0)) * 0.121;
                sum += texture2D(uTex, clamp(vUv + vec2(0.0, stepOff.y * 3.1), 0.0, 1.0)) * 0.071;
                sum += texture2D(uTex, clamp(vUv - vec2(0.0, stepOff.y * 3.1), 0.0, 1.0)) * 0.071;
                if (uFxType == 3) {
                    float d = length(vUv - 0.5);
                    float focusR = mix(0.16, 0.44, p2);
                    float mask = smoothstep(focusR * 0.65, focusR * 1.25, d);
                    gl_FragColor = mix(base, sum, mask * clamp(p1 * 1.15, 0.0, 1.0));
                } else {
                    gl_FragColor = mix(base, sum, p3 * 0.4 + 0.6);
                }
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
