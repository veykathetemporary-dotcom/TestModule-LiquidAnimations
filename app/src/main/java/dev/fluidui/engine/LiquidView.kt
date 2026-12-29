package dev.fluidui.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Typeface
import android.animation.ValueAnimator
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import kotlin.math.roundToInt
import kotlin.math.sin

data class NotificationContent(
    val appName: String,
    val title: String,
    val text: String,
    val icon: Drawable?,
)

/**
 * Draws the liquid and the notification. It draws nothing until it has real content.
 * It only needs a Context, so the same view can later be attached inside System UI.
 */
class LiquidView(context: Context) : View(context) {

    var settings = LiquidSettings()
        set(value) {
            field = value.sanitized()
            timeline = LiquidTimeline(field)
            requestLayout()
            invalidate()
        }

    var tint: Int = 0xFF8FB8FF.toInt()
        set(value) {
            field = value
            invalidate()
        }

    var content: NotificationContent? = null
        set(value) {
            field = value
            contentDescription = value?.let { "${it.appName}: ${it.title}. ${it.text}" }
            replay()
        }

    /** When set, shows one frozen moment of the animation instead of playing it. */
    var scrubMs: Float? = null
        set(value) {
            field = value
            invalidate()
        }

    val durationMs: Float get() = timeline.totalMs

    private var timeline = LiquidTimeline(settings)
    private var startedAt = NOT_STARTED
    private val density = resources.displayMetrics.density
    private val shader = RuntimeShader(SHADER)
    private val liquidPaint = Paint().apply { shader = this@LiquidView.shader }
    private val dropData = FloatArray(20)
    private val clip = Path()
    private val dismissPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFEAF5FF.toInt() }
    private var dismissProgress = -1f
    private var dismissAnimator: ValueAnimator? = null
    private val hitboxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF63D8FF.toInt(); style = Paint.Style.STROKE; strokeWidth = 2f * density; pathEffect = android.graphics.DashPathEffect(floatArrayOf(8f * density, 5f * density), 0f) }
    var showHitbox: Boolean = false
        set(value) { field = value; invalidate() }
    private val namePaint = textPaint(12f, 0xFF48536A.toInt(), false)
    private val titlePaint = textPaint(15f, 0xFF0E1524.toInt(), true)
    private val bodyPaint = textPaint(13f, 0xFF273044.toInt(), false)

    fun dismissWithDroplets(onEnd: () -> Unit) {
        dismissAnimator?.cancel()
        dismissProgress = 0f
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            // Each selected droplet gets its own evaporation beat, followed by a short finish.
            duration = (settings.droplets * 190L + 520L)
            addUpdateListener {
                dismissProgress = it.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    dismissProgress = -1f
                    dismissAnimator = null
                    onEnd()
                }
            })
        }
        dismissAnimator = animator
        animator.start()
    }

    fun replay() {
        startedAt = NOT_STARTED
        scrubMs = null
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = ((settings.topDp + settings.heightDp + 28f) * density).roundToInt()
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), height)
    }

    private fun hitbox(): Hitbox {
        val w = width * settings.widthFraction
        val spare = (width - w) / 2f
        val x = spare + (settings.offsetXDp * density).coerceIn(-spare, spare)
        return Hitbox(x, settings.topDp * density, w, settings.heightDp * density)
    }

    override fun onDraw(canvas: Canvas) {
        val box = hitbox()
        val item = content
        if (item != null) {
            val now = SystemClock.uptimeMillis()
            if (startedAt == NOT_STARTED) startedAt = now
            val time = scrubMs ?: (now - startedAt).toFloat()
            val frame = timeline.frame(time, box, density)
            val dismissing = dismissProgress >= 0f
            if (dismissing) canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255f * (1f - dismissProgress)).toInt())
            drawLiquid(canvas, box, frame)
            drawContent(canvas, box, frame, item)
            if (dismissing) {
                canvas.restore()
                val p = dismissProgress
                val count = settings.droplets.coerceIn(2, 5)
                val beat = 1f / count
                // A soft notification-coloured glow waits at the top edge and brightens
                // as each droplet is pulled into it.
                val active = (p / beat).toInt().coerceAtMost(count - 1)
                val local = ((p - active * beat) / beat).coerceIn(0f, 1f)
                val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = tint
                    alpha = (150f * settings.opacity * (1f - p * 0.35f)).toInt().coerceIn(0, 255)
                    maskFilter = android.graphics.BlurMaskFilter(22f * density, android.graphics.BlurMaskFilter.Blur.NORMAL)
                }
                canvas.drawRoundRect(
                    RectF(width * 0.16f, -18f * density, width * 0.84f, 12f * density),
                    18f * density, 18f * density, glowPaint
                )
                // Pull one droplet at a time upwards; it shrinks and fades into the glow.
                for (i in 0 until count) {
                    val start = i * beat
                    val q = ((p - start) / beat).coerceIn(0f, 1f)
                    if (p < start || q >= 1f) continue
                    val x = width * (0.5f + (i - (count - 1) / 2f) * 0.105f)
                    val fromY = box.top + box.height * (0.25f + i.toFloat() / count * 0.65f)
                    val y = fromY * (1f - q)
                    val radius = (9f + 5f * (1f - q)) * density * (1f - q * 0.82f)
                    dismissPaint.color = tint
                    dismissPaint.alpha = (255f * settings.opacity * (1f - q)).toInt().coerceIn(0, 255)
                    canvas.drawOval(x - radius * 0.7f, y - radius, x + radius * 0.7f, y + radius, dismissPaint)
                }
                // A quick translucent vapour sweep traces the perimeter of the popup.
                val steam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (2.5f + 2f * (1f - p)) * density
                    color = tint
                    alpha = (105f * settings.opacity * (1f - p)).toInt().coerceIn(0, 255)
                    maskFilter = android.graphics.BlurMaskFilter(8f * density, android.graphics.BlurMaskFilter.Blur.NORMAL)
                }
                val edge = RectF(2f * density, 2f * density, width - 2f * density, height - 2f * density)
                canvas.drawRoundRect(edge, 28f * density, 28f * density, steam)
            }
            if (scrubMs == null && !frame.done && !dismissing) postInvalidateOnAnimation()
        }
        if (showHitbox) {
            canvas.drawRoundRect(
                RectF(box.left, box.top, box.left + box.width, box.top + box.height),
                settings.cornerDp * density,
                settings.cornerDp * density,
                hitboxPaint,
            )
        }
    }

    private fun drawLiquid(canvas: Canvas, box: Hitbox, frame: LiquidFrame) {
        dropData.fill(0f)
        frame.drops.forEachIndexed { i, d ->
            dropData[i * 4] = d.x
            dropData[i * 4 + 1] = d.y
            dropData[i * 4 + 2] = d.radiusX
            dropData[i * 4 + 3] = d.radiusY
        }
        val lip = frame.lip
        shader.setFloatUniform("body", box.left, box.top, box.left + box.width, box.top + box.height * frame.reveal)
        shader.setFloatUniform("corner", settings.cornerDp * density)
        shader.setFloatUniform("drops", dropData)
        shader.setFloatUniform("lip", lip?.x ?: 0f, lip?.y ?: 0f, lip?.radiusX ?: 0f, lip?.radiusY ?: 0f)
        shader.setFloatUniform("blend", 18f * density)
        shader.setFloatUniform("edge", density)
        shader.setFloatUniform("wave", frame.ripple)
        shader.setFloatUniform("phase", frame.phase)
        shader.setFloatUniform("tint", Color.red(tint) / 255f, Color.green(tint) / 255f, Color.blue(tint) / 255f)
        shader.setFloatUniform("opacity", settings.opacity)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), liquidPaint)
    }

    /** The real text is clipped to the part of the surface the droplets have filled. */
    private fun drawContent(canvas: Canvas, box: Hitbox, frame: LiquidFrame, item: NotificationContent) {
        if (frame.reveal <= 0f) return
        val front = box.top + box.height * frame.reveal
        val right = box.left + box.width

        clip.reset()
        clip.moveTo(box.left, box.top)
        clip.lineTo(right, box.top)
        var x = right
        while (x > box.left) {
            clip.lineTo(x, front + sin(x * 0.025f + frame.phase) * frame.ripple)
            x -= 8f
        }
        clip.lineTo(box.left, front + sin(box.left * 0.025f + frame.phase) * frame.ripple)
        clip.close()

        val saved = canvas.save()
        canvas.clipPath(clip)

        val pad = 16f * density
        val iconSize = (36f * density).roundToInt()
        item.icon?.let {
            val left = (box.left + pad).roundToInt()
            val top = (box.top + pad).roundToInt()
            it.setBounds(left, top, left + iconSize, top + iconSize)
            it.draw(canvas)
        }

        val textLeft = box.left + pad + iconSize + 12f * density
        val textWidth = (right - pad - textLeft).roundToInt().coerceAtLeast(1)
        drawLine(canvas, item.appName, namePaint, textLeft, box.top + 24f * density, textWidth)
        drawLine(canvas, item.title, titlePaint, textLeft, box.top + 45f * density, textWidth)

        val bodyTop = box.top + 52f * density
        val lineHeight = bodyPaint.fontSpacing
        val lines = ((box.top + box.height - bodyTop - 8f * density) / lineHeight).toInt()
        if (lines > 0 && item.text.isNotEmpty()) {
            val layout = StaticLayout.Builder
                .obtain(item.text, 0, item.text.length, bodyPaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(lines)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
            canvas.translate(textLeft, bodyTop)
            layout.draw(canvas)
        }
        canvas.restoreToCount(saved)
    }

    private fun drawLine(canvas: Canvas, value: String, paint: TextPaint, x: Float, baseline: Float, width: Int) {
        val shown = TextUtils.ellipsize(value, paint, width.toFloat(), TextUtils.TruncateAt.END)
        canvas.drawText(shown, 0, shown.length, x, baseline, paint)
    }

    private fun textPaint(sizeSp: Float, color: Int, bold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).also {
        it.textSize = sizeSp * resources.displayMetrics.density * resources.configuration.fontScale.coerceAtMost(1.15f)
        it.color = color
        if (bold) it.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private companion object {
        const val NOT_STARTED = -1L

        // AGSL. Every shape is a distance field; a smooth union makes droplets
        // stretch and merge like liquid instead of overlapping like circles.
        const val SHADER = """
            uniform float4 body;
            uniform float corner;
            uniform float4 drops[5];
            uniform float4 lip;
            uniform float blend;
            uniform float edge;
            uniform float wave;
            uniform float phase;
            uniform float3 tint;
            uniform float opacity;

            float smoothUnion(float a, float b, float k) {
                float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
                return mix(b, a, h) - k * h * (1.0 - h);
            }

            float ellipse(float2 p, float2 r) {
                return (length(p / r) - 1.0) * min(r.x, r.y);
            }

            float roundBox(float2 p, float2 size, float r) {
                float2 q = abs(p) - size + r;
                return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
            }

            float scene(float2 p) {
                float d = 100000.0;
                if (body.w - body.y > 0.5) {
                    float2 center = (body.xy + body.zw) * 0.5;
                    float2 size = (body.zw - body.xy) * 0.5;
                    float2 q = p;
                    q.y -= sin(p.x * 0.025 + phase) * wave * clamp((p.y - center.y) / size.y, 0.0, 1.0);
                    d = roundBox(q - center, size, min(corner, min(size.x, size.y)));
                }
                for (int i = 0; i < 5; i++) {
                    float4 drop = drops[i];
                    if (drop.z > 0.5 && drop.w > 0.5) {
                        d = smoothUnion(d, ellipse(p - drop.xy, drop.zw), blend);
                    }
                }
                if (lip.z > 0.5 && lip.w > 0.5) {
                    d = smoothUnion(d, ellipse(p - lip.xy, lip.zw), blend);
                }
                return d;
            }

            half4 main(float2 p) {
                float d = scene(p);
                if (d > edge) return half4(0.0);
                float cover = 1.0 - smoothstep(-edge, edge, d);
                float2 slope = float2(
                    scene(p + float2(edge, 0.0)) - scene(p - float2(edge, 0.0)),
                    scene(p + float2(0.0, edge)) - scene(p - float2(0.0, edge)));
                float2 normal = slope / max(length(slope), 0.0001);
                float rim = smoothstep(-9.0 * edge, 0.0, d);
                float light = max(dot(normal, float2(-0.53, -0.85)), 0.0);
                float bounce = max(dot(normal, float2(0.53, 0.85)), 0.0);
                // Keep the body milk-white; the accent only colours it gently.
                float3 soft = mix(tint, float3(1.0), 0.45);
                float3 milk = mix(float3(0.98, 0.99, 1.0), soft, 0.22);
                float3 color = mix(milk, soft, rim * 0.55);
                color += rim * (light * 0.40 + bounce * 0.18);
                color = clamp(color, 0.0, 1.0);
                float alpha = cover * clamp(opacity + rim * 0.12, 0.0, 1.0);
                return half4(half3(color * alpha), half(alpha));
            }
        """
    }
}
