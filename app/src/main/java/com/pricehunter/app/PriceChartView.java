package com.pricehunter.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class PriceChartView extends View {
    private final List<Double> prices = new ArrayList<>();
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public PriceChartView(Context context) { super(context); init(); }
    public PriceChartView(Context context, AttributeSet attrs) { super(context, attrs); init(); }

    private void init() {
        linePaint.setColor(Color.parseColor("#1A237E"));
        linePaint.setStrokeWidth(6f);
        linePaint.setStyle(Paint.Style.STROKE);
        dotPaint.setColor(Color.parseColor("#2E7D32"));
        dotPaint.setStyle(Paint.Style.FILL);
        gridPaint.setColor(Color.parseColor("#E0E0E0"));
        gridPaint.setStrokeWidth(2f);
        textPaint.setColor(Color.parseColor("#455A64"));
        textPaint.setTextSize(28f);
    }

    public void setPrices(List<Double> newPrices) {
        prices.clear();
        if (newPrices != null) prices.addAll(newPrices);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (prices.isEmpty()) {
            canvas.drawText("لا توجد بيانات كافية للرسم البياني", 24f, h / 2f, textPaint);
            return;
        }
        float padL = 24f, padR = 24f, padT = 40f, padB = 40f;
        float plotW = Math.max(1f, w - padL - padR);
        float plotH = Math.max(1f, h - padT - padB);

        double min = Double.MAX_VALUE, max = Double.MIN_VALUE;
        for (double p : prices) {
            if (p < min) min = p;
            if (p > max) max = p;
        }
        double range = Math.max(1.0, max - min);

        canvas.drawLine(padL, padT, w - padR, padT, gridPaint);
        canvas.drawLine(padL, h - padB, w - padR, h - padB, gridPaint);
        canvas.drawText(String.format(Locale.US, "أعلى: %.0f ج", max), padL, 28f, textPaint);
        canvas.drawText(String.format(Locale.US, "أقل: %.0f ج", min), padL, h - 10f, textPaint);

        Path path = new Path();
        int n = prices.size();
        for (int i = 0; i < n; i++) {
            float x = n == 1 ? padL + plotW / 2f : padL + (i * plotW / (n - 1));
            float y = (float) (padT + plotH - ((prices.get(i) - min) / range) * plotH);
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        if (n > 1) canvas.drawPath(path, linePaint);

        for (int i = 0; i < n; i++) {
            float x = n == 1 ? padL + plotW / 2f : padL + (i * plotW / (n - 1));
            float y = (float) (padT + plotH - ((prices.get(i) - min) / range) * plotH);
            dotPaint.setColor(prices.get(i) == min ? Color.parseColor("#2E7D32") : Color.parseColor("#1A237E"));
            canvas.drawCircle(x, y, 9f, dotPaint);
        }
    }
}
