package com.cynorra.loadly;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.Nullable;

/**
 * Offline route preview drawn on Canvas: dark grid, an arc that keeps the real
 * bearing between the two cities, and distance/ETA. No map tiles, no API key.
 */
public class RouteMapView extends View {

    private boolean compactMode = false;
    private boolean imperial = false;
    private String originLabel = "";
    private String destLabel = "";
    private String tapHintLabel = "";
    private GeoCoordResolver.LatLng origin;
    private GeoCoordResolver.LatLng dest;
    /** False while either end is only a country centre: no distance is shown then. */
    private boolean citiesKnown;

    private Runnable onRouteResolved;
    private float routeProgress = 1f;
    private ValueAnimator routeAnimator;

    private String currentRouteKey = "";

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint routeGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint routeLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint routeDashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint originHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint originDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint destHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint destDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path fullPath = new Path();
    private final Path animatedPath = new Path();
    private final Path clipPath = new Path();
    private final RectF boundsRect = new RectF();
    private final RectF pillRect = new RectF();

    public RouteMapView(Context context) {
        super(context);
        init();
    }

    public RouteMapView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public RouteMapView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        float dp = getResources().getDisplayMetrics().density;

        bgPaint.setColor(0xFF0B0F16);

        gridPaint.setColor(0x16FFFFFF);
        gridPaint.setStrokeWidth(1f * dp);
        gridPaint.setStyle(Paint.Style.STROKE);

        routeGlowPaint.setStyle(Paint.Style.STROKE);
        routeGlowPaint.setStrokeCap(Paint.Cap.ROUND);
        routeGlowPaint.setColor(0x38FB720A);

        routeLinePaint.setStyle(Paint.Style.STROKE);
        routeLinePaint.setStrokeCap(Paint.Cap.ROUND);

        routeDashPaint.setStyle(Paint.Style.STROKE);
        routeDashPaint.setStrokeCap(Paint.Cap.ROUND);
        routeDashPaint.setColor(0x55FFFFFF);
        routeDashPaint.setPathEffect(new DashPathEffect(new float[]{4f * dp, 6f * dp}, 0));

        originHaloPaint.setColor(0x3834D399);
        originDotPaint.setColor(0xFF34D399);

        destHaloPaint.setColor(0x40FB720A);
        destDotPaint.setColor(0xFFFB720A);

        dotCorePaint.setColor(0xFFFFFFFF);

        pillBgPaint.setColor(0xCC0D1117);
        pillStrokePaint.setStyle(Paint.Style.STROKE);
        pillStrokePaint.setStrokeWidth(1f * dp);
        pillStrokePaint.setColor(0x28FFFFFF);

        pillTextPaint.setColor(0xFFF3F4F6);
        pillTextPaint.setFakeBoldText(true);

        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(1f * dp);
        borderPaint.setColor(0x22FFFFFF);
    }

    public void setCompactMode(boolean compact) {
        this.compactMode = compact;
        invalidate();
    }

    public void setTapHintLabel(String label) {
        this.tapHintLabel = label != null ? label : "";
        invalidate();
    }

    /** Runs whenever the coordinates are (re)resolved. Set before {@link #setRoute}. */
    public void setOnRouteResolved(Runnable listener) {
        this.onRouteResolved = listener;
    }

    /** The distance shown on the map, in miles or km; 0 while unknown. */
    public int estimatedDistance() {
        return citiesKnown ? GeoCoordResolver.estimateRoadDistance(origin, dest, imperial) : 0;
    }

    /** Bind route cities; resolves coordinates automatically and animates the arc in detail mode. */
    public void setRoute(String originCity, String originCountry,
                         String destCity, String destCountry,
                         boolean isImperial) {
        this.originLabel = shortCity(originCity);
        this.destLabel = shortCity(destCity);
        this.imperial = isImperial;

        String newKey = (originCity + "|" + destCity + "|" + compactMode);
        boolean routeChanged = !newKey.equals(currentRouteKey);
        currentRouteKey = newKey;

        GeoCoordResolver.LatLng fastO = GeoCoordResolver.lookupFast(originCity, originCountry);
        GeoCoordResolver.LatLng fastD = GeoCoordResolver.lookupFast(destCity, destCountry);
        this.origin = fastO;
        this.dest = fastD;
        this.citiesKnown = GeoCoordResolver.isCityKnown(originCity, originCountry)
                && GeoCoordResolver.isCityKnown(destCity, destCountry);
        if (onRouteResolved != null) onRouteResolved.run();

        if (routeChanged) {
            if (!compactMode) {
                animateRouteArc();
            } else {
                routeProgress = 1f;
            }
        }

        invalidate();

        // Async refine via Geocoder if an obscure city wasn't in our 250+ hub table
        GeoCoordResolver.resolveAsync(getContext(), originCity, originCountry, destCity, destCountry, (o, d) -> {
            if (!newKey.equals(currentRouteKey)) return;
            boolean changed = (this.origin == null || this.dest == null
                    || Math.abs(this.origin.lat - o.lat) > 0.05
                    || Math.abs(this.dest.lat - d.lat) > 0.05);
            this.origin = o;
            this.dest = d;
            boolean known = GeoCoordResolver.isCityKnown(originCity, originCountry)
                    && GeoCoordResolver.isCityKnown(destCity, destCountry);
            changed |= known != citiesKnown;
            citiesKnown = known;
            if (changed) invalidate();
            if (onRouteResolved != null) onRouteResolved.run();
        });
    }

    private void animateRouteArc() {
        if (routeAnimator != null) routeAnimator.cancel();
        routeProgress = 0f;
        routeAnimator = ValueAnimator.ofFloat(0f, 1f);
        routeAnimator.setDuration(680);
        routeAnimator.setInterpolator(new DecelerateInterpolator(2.0f));
        routeAnimator.addUpdateListener(anim -> {
            routeProgress = (float) anim.getAnimatedValue();
            invalidate();
        });
        routeAnimator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (routeAnimator != null) routeAnimator.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float dp = getResources().getDisplayMetrics().density;
        float radius = (compactMode ? 14f : 18f) * dp;

        boundsRect.set(0, 0, w, h);
        clipPath.reset();
        clipPath.addRoundRect(boundsRect, radius, radius, Path.Direction.CW);

        int save = canvas.save();
        canvas.clipPath(clipPath);

        // 1. Base obsidian surface
        canvas.drawRect(boundsRect, bgPaint);

        // 2. Cartographic gridlines
        float step = (compactMode ? 22f : 28f) * dp;
        for (float x = step; x < w; x += step) {
            canvas.drawLine(x, 0, x, h, gridPaint);
        }
        for (float y = step; y < h; y += step) {
            canvas.drawLine(0, y, w, y, gridPaint);
        }

        // 3. Project origin & destination points onto canvas
        float ox, oy, dx, dy;
        if (origin != null && dest != null) {
            // Preserve the geographic bearing inside a box that leaves room for the pills
            double dLng = dest.lng - origin.lng;
            double dLat = -(dest.lat - origin.lat); // screen Y goes down
            double len = Math.hypot(dLng, dLat);
            float padX = (compactMode ? 18f : 36f) * dp;
            float padTop = (compactMode ? 14f : 48f) * dp;
            float padBottom = (compactMode ? 24f : 48f) * dp;
            float cx = w * 0.5f;
            float cy = padTop + (h - padTop - padBottom) * 0.5f;
            float rx = (w - padX * 2f) * 0.45f;
            float ry = (h - padTop - padBottom) * 0.42f;
            if (len > 0.01) {
                float ux = (float) (dLng / len);
                float uy = (float) (dLat / len);
                ox = cx - ux * rx;
                oy = cy - uy * ry;
                dx = cx + ux * rx;
                dy = cy + uy * ry;
            } else {
                ox = padX;
                oy = cy + ry * 0.4f;
                dx = w - padX;
                dy = cy - ry * 0.4f;
            }
        } else {
            // Fallback stylized diagonal corridor when coordinates unknown
            float padX = (compactMode ? 18f : 36f) * dp;
            float padY = (compactMode ? 20f : 38f) * dp;
            ox = padX;
            oy = h - padY - (compactMode ? 12f * dp : 0f);
            dx = w - padX;
            dy = padY;
        }

        // 4. Curved Bezier route arc
        float midX = (ox + dx) * 0.5f;
        float midY = (oy + dy) * 0.5f;
        float vx = dx - ox;
        float vy = dy - oy;
        float distPx = (float) Math.hypot(vx, vy);
        float curveLift = Math.min(distPx * 0.24f, (compactMode ? 16f : 34f) * dp);
        // Curve gently upward
        float ctrlX = midX - (vy / Math.max(distPx, 1f)) * (vy < 0 ? -curveLift : curveLift) * 0.35f;
        float ctrlY = midY - curveLift;

        fullPath.reset();
        fullPath.moveTo(ox, oy);
        fullPath.quadTo(ctrlX, ctrlY, dx, dy);

        Path drawPath = fullPath;
        if (routeProgress < 0.99f) {
            animatedPath.reset();
            PathMeasure pm = new PathMeasure(fullPath, false);
            pm.getSegment(0, pm.getLength() * routeProgress, animatedPath, true);
            drawPath = animatedPath;
        }

        routeGlowPaint.setStrokeWidth((compactMode ? 5.5f : 8.5f) * dp);
        canvas.drawPath(drawPath, routeGlowPaint);

        routeLinePaint.setStrokeWidth((compactMode ? 2.2f : 3.0f) * dp);
        routeLinePaint.setShader(new LinearGradient(ox, oy, dx, dy,
                0xFF34D399, 0xFFFB720A, Shader.TileMode.CLAMP));
        canvas.drawPath(drawPath, routeLinePaint);

        if (!compactMode) {
            routeDashPaint.setStrokeWidth(1.2f * dp);
            canvas.drawPath(drawPath, routeDashPaint);
        }

        // 5. Origin (Emerald) & Destination (Amber/Orange) markers
        float haloR = (compactMode ? 6.5f : 10f) * dp;
        float dotR = (compactMode ? 3.5f : 5.2f) * dp;
        float coreR = (compactMode ? 1.4f : 2.1f) * dp;

        canvas.drawCircle(ox, oy, haloR, originHaloPaint);
        canvas.drawCircle(ox, oy, dotR, originDotPaint);
        canvas.drawCircle(ox, oy, coreR, dotCorePaint);

        if (routeProgress > 0.85f) {
            canvas.drawCircle(dx, dy, haloR, destHaloPaint);
            canvas.drawCircle(dx, dy, dotR, destDotPaint);
            canvas.drawCircle(dx, dy, coreR, dotCorePaint);
        }

        // 6. Labels & Pills
        if (compactMode) {
            // Single clean distance pill at bottom center of mini-map
            String distText = citiesKnown
                    ? GeoCoordResolver.formatDistanceShort(origin, dest, imperial) : "";
            if (!distText.isEmpty()) {
                pillTextPaint.setTextSize(9.5f * dp);
                float tw = pillTextPaint.measureText(distText);
                float ph = 16f * dp;
                float pw = tw + 10f * dp;
                float left = (w - pw) * 0.5f;
                float top = h - ph - 5f * dp;
                pillRect.set(left, top, left + pw, top + ph);
                canvas.drawRoundRect(pillRect, 8f * dp, 8f * dp, pillBgPaint);
                canvas.drawRoundRect(pillRect, 8f * dp, 8f * dp, pillStrokePaint);
                Paint.FontMetrics fm = pillTextPaint.getFontMetrics();
                float textY = pillRect.centerY() - (fm.ascent + fm.descent) * 0.5f;
                canvas.drawText(distText, left + 5f * dp, textY, pillTextPaint);
            }
        } else {
            // Top-left floating glass distance & ETA pill
            String distEta = citiesKnown
                    ? GeoCoordResolver.formatDistanceAndEta(origin, dest, imperial) : "";
            if (!distEta.isEmpty()) {
                drawPill(canvas, distEta, 10f * dp, 10f * dp, 11f * dp, 0xFFF3F4F6, dp);
            }
            // Bottom-right "Open Maps ↗" subtle pill
            if (!tapHintLabel.isEmpty()) {
                pillTextPaint.setTextSize(10.5f * dp);
                float tw = pillTextPaint.measureText(tapHintLabel);
                float pw = tw + 16f * dp;
                float ph = 24f * dp;
                drawPill(canvas, tapHintLabel, w - pw - 10f * dp, h - ph - 10f * dp, 10.5f * dp, 0xFFFB720A, dp);
            }
            // City micro-labels near pins (only if pins are far enough apart to avoid overlap)
            if (distPx > 65f * dp) {
                drawPinLabel(canvas, originLabel, ox, oy, w, h, 0xFF34D399, dp);
                drawPinLabel(canvas, destLabel, dx, dy, w, h, 0xFFFB720A, dp);
            }
        }

        canvas.restoreToCount(save);

        // Outer glass border
        canvas.drawRoundRect(boundsRect, radius, radius, borderPaint);
    }

    private void drawPill(Canvas canvas, String text, float left, float top, float textSizePx, int textColor, float dp) {
        pillTextPaint.setTextSize(textSizePx);
        pillTextPaint.setColor(textColor);
        float tw = pillTextPaint.measureText(text);
        float ph = 24f * dp;
        float pw = tw + 16f * dp;
        pillRect.set(left, top, left + pw, top + ph);
        canvas.drawRoundRect(pillRect, 12f * dp, 12f * dp, pillBgPaint);
        canvas.drawRoundRect(pillRect, 12f * dp, 12f * dp, pillStrokePaint);
        Paint.FontMetrics fm = pillTextPaint.getFontMetrics();
        float textY = pillRect.centerY() - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText(text, left + 8f * dp, textY, pillTextPaint);
    }

    private void drawPinLabel(Canvas canvas, String label, float px, float py, int w, int h, int accentColor, float dp) {
        if (label == null || label.isEmpty()) return;
        pillTextPaint.setTextSize(10f * dp);
        pillTextPaint.setColor(accentColor);
        float tw = pillTextPaint.measureText(label);
        float pw = tw + 10f * dp;
        float ph = 18f * dp;
        float left = Math.max(8f * dp, Math.min(w - pw - 8f * dp, px - pw * 0.5f));
        float top = (py > h * 0.55f) ? (py - ph - 10f * dp) : (py + 10f * dp);
        top = Math.max(36f * dp, Math.min(h - ph - 36f * dp, top));
        pillRect.set(left, top, left + pw, top + ph);
        canvas.drawRoundRect(pillRect, 9f * dp, 9f * dp, pillBgPaint);
        Paint.FontMetrics fm = pillTextPaint.getFontMetrics();
        float textY = pillRect.centerY() - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText(label, left + 5f * dp, textY, pillTextPaint);
    }

    private static String shortCity(String city) {
        if (city == null) return "";
        String t = city.trim();
        int idx = t.indexOf(',');
        if (idx > 0) t = t.substring(0, idx).trim();
        return t.length() > 14 ? t.substring(0, 13) + "…" : t;
    }
}
