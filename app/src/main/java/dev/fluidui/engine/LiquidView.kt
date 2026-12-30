package dev.fluidui.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RuntimeShader
import android.graphics.Typeface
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
            val previous = field
            field = value
            contentDescription = value?.let { "${it.appName}: ${it.title}. ${it.text}" }
            if (previous != null && value != null) {
                if (previous.title != value.title || previous.appName != value.appName) {
                    // A track/activity change gets its own contained impact transition;
                    // do not replay the full entrance for every metadata/progress update.
                    trackTransitionFrom = previous
                    trackTransitionStartedAt = SystemClock.uptimeMillis()
                    scrubMs = null
                    if (startedAt == NOT_STARTED) startedAt = SystemClock.uptimeMillis()
                }
                invalidate()
            } else {
                trackTransitionFrom = null
                trackTransitionStartedAt = NOT_STARTED
                replay()
            }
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
    private var trackTransitionFrom: NotificationContent? = null
    private var trackTransitionStartedAt = NOT_STARTED
    private val impactPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    private val shader = RuntimeShader(SHADER)
    private val liquidPaint = Paint().apply { shader = this@LiquidView.shader }
    private val dropData = FloatArray(20)
    private val clip = Path()
    private val namePaint = textPaint(12f, 0xFF48536A.toInt(), false)
    private val titlePaint = textPaint(15f, 0xFF0E1524.toInt(), true)
    private val bodyPaint = textPaint(13f, 0xFF273044.toInt(), false)

    fun replay() {
        trackTransitionFrom = null
        trackTransitionStartedAt = NOT_STARTED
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
        val item = content ?: return
        val now = SystemClock.uptimeMillis()
        if (startedAt == NOT_STARTED) startedAt = now
        val time = scrubMs ?: (now - startedAt).toFloat()
        val box = hitbox()
        val frame = timeline.frame(time, box, density)

        drawLiquid(canvas, box, frame)
        val oldItem = trackTransitionFrom
        val transitionTime = if (trackTransitionStartedAt == NOT_STARTED) Long.MAX_VALUE
            else now - trackTransitionStartedAt
        if (oldItem != null && transitionTime in 0L..620L) {
            val progress = (transitionTime / 620f).coerceIn(0f, 1f)
            val shake = if (transitionTime < 190L) {
                sin(transitionTime * 0.075f).toFloat() * 3.2f * density * (1f - progress)
            } else 0f
            val saved = canvas.save()
            canvas.translate(shake, 0f)
            drawContent(canvas, box, frame, oldItem, ((1f - progress) * 255f).toInt())
            drawContent(canvas, box, frame, item, (progress * 255f).toInt())
            canvas.restoreToCount(saved)
            drawTrackImpact(canvas, box, progress, transitionTime)
            postInvalidateOnAnimation()
        } else {
            trackTransitionFrom = null
            drawContent(canvas, box, frame, item)
        }

        if (scrubMs == null && !frame.done) postInvalidateOnAnimation()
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
    private fun drawContent(canvas: Canvas, box: Hitbox, frame: LiquidFrame, item: NotificationContent, alpha: Int = 255) {
        if (frame.reveal <= 0f || alpha <= 0) return
        val oldNameAlpha = namePaint.alpha
        val oldTitleAlpha = titlePaint.alpha
        val oldBodyAlpha = bodyPaint.alpha
        namePaint.alpha = alpha
        titlePaint.alpha = alpha
        bodyPaint.alpha = alpha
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
            val oldAlpha = it.alpha
            it.alpha = alpha
            it.setBounds(left, top, left + iconSize, top + iconSize)
            it.draw(canvas)
            it.alpha = oldAlpha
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
        namePaint.alpha = oldNameAlpha
        titlePaint.alpha = oldTitleAlpha
        bodyPaint.alpha = oldBodyAlpha
    }

    /** Small liquid fragments fly into the app mark, impact, then merge into the new title. */
    private fun drawTrackImpact(canvas: Canvas, box: Hitbox, progress: Float, elapsed: Long) {
        val startX = box.left + box.width * 0.72f
        val startY = box.top + box.height * 0.52f
        val endX = box.left + 34f * density
        val endY = box.top + 34f * density
        for (i in 0 until 5) {
            val local = ((progress - i * 0.055f) / (1f - i * 0.055f)).coerceIn(0f, 1f)
            if (local <= 0f || local >= 1f) continue
            val eased = local * local * (3f - 2f * local)
            val x = startX + (endX - startX) * eased
            val y = startY + (endY - startY) * eased - sin(local * Math.PI).toFloat() * 24f * density
            val radius = (4.8f - local * 2.2f) * density
            impactPaint.style = Paint.Style.FILL
            impactPaint.color = Color.argb(((1f - local) * 190f).toInt(), 255, 255, 255)
            canvas.drawCircle(x, y, radius, impactPaint)
        }
        if (elapsed < 260L) {
            val impact = (elapsed / 260f).coerceIn(0f, 1f)
            val ring = (8f + impact * 25f) * density
            impactPaint.style = Paint.Style.STROKE
            impactPaint.strokeWidth = 1.4f * density
            impactPaint.color = Color.argb(((1f - impact) * 150f).toInt(), 255, 255, 255)
            canvas.drawCircle(endX, endY, ring, impactPaint)
            impactPaint.style = Paint.Style.FILL
        }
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
