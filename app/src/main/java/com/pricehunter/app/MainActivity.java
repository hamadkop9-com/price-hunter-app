package com.pricehunter.app;

import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class MainActivity extends AppCompatActivity {

    private TextInputEditText etProductUrl, etTargetPrice;
    private MaterialButton btnAnalyze, btnPaste, btnServerSettings, btnShareDeal, btnOpenStore;
    private LinearProgressIndicator progressBar;
    private TextView tvStatus, tvStoreName, tvBadge, tvProductTitle, tvCurrentPrice, tvMinPrice, tvAvgPrice, tvMaxPrice, tvAdvice;
    private TextView tvDealScore, tvScoreConfidence;
    private LinearProgressIndicator scoreProgress;
    private ImageView ivProductImage;
    private MaterialCardView cardResult;
    private LinearLayout screenScan, screenWatchlist, screenDeals, watchlistContainer, dealsContainer;
    private BottomNavigationView bottomNav;

    private SharedPreferences prefs;
    private String lastAnalyzedUrl = "";
    private String lastShareSummary = "";

    private PriceChartView chartView;
    private TextView tvHistoryLog;

    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(chain -> {
                Request orig = chain.request();
                String key = prefs != null ? prefs.getString("api_key", "").trim() : "";
                if (!key.isEmpty()) {
                    return chain.proceed(orig.newBuilder().header("X-API-Key", key).build());
                }
                return chain.proceed(orig);
            })
            .build();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            setContentView(R.layout.activity_main);
            prefs = getSharedPreferences("PriceHunterPrefs", MODE_PRIVATE);
            initViews();
            setupListeners();
            handleIncomingShareIntent(getIntent());
        } catch (Throwable t) {
            TextView errTv = new TextView(this);
            errTv.setText("CRASH:\n" + android.util.Log.getStackTraceString(t));
            errTv.setTextIsSelectable(true);
            errTv.setPadding(32, 64, 32, 32);
            ScrollView sv = new ScrollView(this);
            sv.addView(errTv);
            setContentView(sv);
        }
    }

    private void initViews() {
        etProductUrl = findViewById(R.id.etProductUrl);
        etTargetPrice = findViewById(R.id.etTargetPrice);
        btnAnalyze = findViewById(R.id.btnAnalyze);
        btnPaste = findViewById(R.id.btnPaste);
        btnServerSettings = findViewById(R.id.btnServerSettings);
        btnShareDeal = findViewById(R.id.btnShareDeal);
        btnOpenStore = findViewById(R.id.btnOpenStore);
        progressBar = findViewById(R.id.progressBar);

        tvStatus = findViewById(R.id.tvStatus);
        cardResult = findViewById(R.id.cardResult);
        tvStoreName = findViewById(R.id.tvStoreName);
        tvBadge = findViewById(R.id.tvBadge);
        ivProductImage = findViewById(R.id.ivProductImage);
        tvProductTitle = findViewById(R.id.tvProductTitle);
        tvCurrentPrice = findViewById(R.id.tvCurrentPrice);
        tvMinPrice = findViewById(R.id.tvMinPrice);
        tvAvgPrice = findViewById(R.id.tvAvgPrice);
        tvMaxPrice = findViewById(R.id.tvMaxPrice);
        tvAdvice = findViewById(R.id.tvAdvice);
        tvDealScore = findViewById(R.id.tvDealScore);
        tvScoreConfidence = findViewById(R.id.tvScoreConfidence);
        scoreProgress = findViewById(R.id.scoreProgress);

        screenScan = findViewById(R.id.screenScan);
        screenWatchlist = findViewById(R.id.screenWatchlist);
        screenDeals = findViewById(R.id.screenDeals);
        watchlistContainer = findViewById(R.id.watchlistContainer);
        dealsContainer = findViewById(R.id.dealsContainer);
        bottomNav = findViewById(R.id.bottomNav);
        chartView = new PriceChartView(this);
        chartView.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 320));
        tvHistoryLog = new TextView(this);
        tvHistoryLog.setTextSize(12f);
        tvHistoryLog.setTextColor(Color.parseColor("#37474F"));
        tvHistoryLog.setPadding(0, 12, 0, 12);
        if (tvAdvice.getParent() instanceof LinearLayout) {
            LinearLayout parent = (LinearLayout) tvAdvice.getParent();
            int idx = parent.indexOfChild(tvAdvice) + 1;
            parent.addView(chartView, idx);
            parent.addView(tvHistoryLog, idx + 1);
        }
        LinearLayout quickBar = new LinearLayout(this);
        quickBar.setOrientation(LinearLayout.HORIZONTAL);
        quickBar.setPadding(0, 0, 0, 16);
        MaterialButton btnLiveSearch = new MaterialButton(this);
        btnLiveSearch.setText("🔎 بحث في المتاجر");
        btnLiveSearch.setOnClickListener(v -> showLiveSearchDialog());
        MaterialButton btnAlertsLog = new MaterialButton(this);
        btnAlertsLog.setText("🔔 سجل التنبيهات");
        btnAlertsLog.setOnClickListener(v -> loadAlertsDialog());
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bLp.setMargins(6, 0, 6, 0);
        btnLiveSearch.setLayoutParams(bLp);
        btnAlertsLog.setLayoutParams(bLp);
        quickBar.addView(btnLiveSearch);
        quickBar.addView(btnAlertsLog);
        screenScan.addView(quickBar, 0);
    }

    private void setupListeners() {
        btnAnalyze.setOnClickListener(v -> sendAnalyzeRequest());

        btnPaste.setOnClickListener(v -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null && clipboard.hasPrimaryClip() && clipboard.getPrimaryClip().getItemCount() > 0) {
                CharSequence text = clipboard.getPrimaryClip().getItemAt(0).getText();
                if (text != null) {
                    String extracted = extractUrl(text.toString());
                    etProductUrl.setText(extracted != null ? extracted : text.toString().trim());
                    Toast.makeText(this, "تم اللصق بنجاح", Toast.LENGTH_SHORT).show();
                }
            }
        });

        btnServerSettings.setOnClickListener(v -> showServerDialog());

        btnShareDeal.setOnClickListener(v -> {
            if (!lastShareSummary.isEmpty()) {
                Intent shareIntent = new Intent(Intent.ACTION_SEND);
                shareIntent.setType("text/plain");
                shareIntent.putExtra(Intent.EXTRA_TEXT, lastShareSummary);
                startActivity(Intent.createChooser(shareIntent, "مشاركة العرض عبر"));
            }
        });

        btnOpenStore.setOnClickListener(v -> {
            if (!lastAnalyzedUrl.isEmpty()) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(lastAnalyzedUrl)));
            }
        });

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            screenScan.setVisibility(id == R.id.nav_scan ? View.VISIBLE : View.GONE);
            screenWatchlist.setVisibility(id == R.id.nav_watchlist ? View.VISIBLE : View.GONE);
            screenDeals.setVisibility(id == R.id.nav_deals ? View.VISIBLE : View.GONE);

            if (id == R.id.nav_watchlist) loadWatchlist();
            if (id == R.id.nav_deals) loadDeals();
            return true;
        });
    }
    private void showServerDialog() {
        String currentServer = prefs.getString("server_url", "http://127.0.0.1:8000");
        String currentKey = prefs.getString("api_key", "");
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 24, 48, 16);
        EditText input = new EditText(this);
        input.setHint("رابط السيرفر (http://127.0.0.1:8000)");
        input.setText(currentServer);
        EditText keyInput = new EditText(this);
        keyInput.setHint("مفتاح الحماية API Key (اختياري)");
        keyInput.setText(currentKey);
        box.addView(input);
        box.addView(keyInput);

        new AlertDialog.Builder(this)
                .setTitle("⚙️ إعدادات السيرفر والحماية")
                .setView(box)
                .setPositiveButton("حفظ", (dialog, which) -> {
                    prefs.edit().putString("api_key", keyInput.getText().toString().trim()).apply();
                    String newUrl = input.getText().toString().trim().replaceAll("/+$", "");
                    if (!newUrl.isEmpty()) {
                        prefs.edit().putString("server_url", newUrl).apply();
                        Toast.makeText(this, "تم حفظ الرابط ✅", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingShareIntent(intent);
    }

    private void handleIncomingShareIntent(Intent intent) {
        if (intent != null && Intent.ACTION_SEND.equals(intent.getAction()) && "text/plain".equals(intent.getType())) {
            String sharedText = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (sharedText != null) {
                bottomNav.setSelectedItemId(R.id.nav_scan);
                String extractedUrl = extractUrl(sharedText);
                etProductUrl.setText(extractedUrl != null ? extractedUrl : sharedText.trim());
                Toast.makeText(this, "تم استلام الرابط جاهز للفحص 🔗", Toast.LENGTH_SHORT).show();
                sendAnalyzeRequest();
            }
        }
    }

    private String extractUrl(String text) {
        Matcher matcher = Pattern.compile("https?://\\S+").matcher(text);
        return matcher.find() ? matcher.group() : null;
    }

    private void sendAnalyzeRequest() {
        String baseUrl = prefs.getString("server_url", "http://127.0.0.1:8000");
        String productUrl = etProductUrl.getText() != null ? etProductUrl.getText().toString().trim() : "";
        String targetStr = etTargetPrice.getText() != null ? etTargetPrice.getText().toString().trim() : "";

        if (productUrl.isEmpty()) {
            Toast.makeText(this, "يرجى إدخال رابط المنتج أولاً", Toast.LENGTH_SHORT).show();
            return;
        }

        btnAnalyze.setEnabled(false);
        btnAnalyze.setText("جاري التحليل...");
        progressBar.setVisibility(View.VISIBLE);
        tvStatus.setVisibility(View.GONE);
        cardResult.setVisibility(View.GONE);

        try {
            JSONObject bodyJson = new JSONObject();
            bodyJson.put("url", productUrl);
            if (!targetStr.isEmpty()) bodyJson.put("target_price", Double.parseDouble(targetStr));

            RequestBody body = RequestBody.create(bodyJson.toString(), MediaType.get("application/json; charset=utf-8"));
            Request request = new Request.Builder().url(baseUrl + "/api/analyze-and-track").post(body).build();

            client.newCall(request).enqueue(new Callback() {
                @Override
                public void onFailure(Call call, IOException e) {
                    runOnUiThread(() -> {
                        resetScanUi();
                        tvStatus.setText("❌ تعذر الاتصال بالسيرفر (" + baseUrl + ")");
                        tvStatus.setVisibility(View.VISIBLE);
                    });
                }

                @Override
                public void onResponse(Call call, Response response) throws IOException {
                    String respStr = response.body() != null ? response.body().string() : "";
                    runOnUiThread(() -> {
                        resetScanUi();
                        if (!response.isSuccessful()) {
                            String msg = respStr; try { msg = new JSONObject(respStr).optString("detail", respStr); } catch (Exception ignored) {} tvStatus.setText("⚠️ تنبيه (" + response.code() + "):\n" + msg);
                            tvStatus.setVisibility(View.VISIBLE);
                            return;
                        }
                        try {
                            displayResult(new JSONObject(respStr), productUrl);
                        } catch (Exception ex) {
                            tvStatus.setText("❌ خطأ في قراءة البيانات: " + ex.getMessage());
                            tvStatus.setVisibility(View.VISIBLE);
                        }
                    });
                }
            });
        } catch (Exception e) {
            resetScanUi();
            tvStatus.setText("❌ خطأ: " + e.getMessage());
            tvStatus.setVisibility(View.VISIBLE);
        }
    }
    private void resetScanUi() {
        btnAnalyze.setEnabled(true);
        btnAnalyze.setText("🔍 فحص وتحليل السعر الآن");
        progressBar.setVisibility(View.GONE);
    }

    private void displayResult(JSONObject json, String productUrl) {
        JSONObject prod = json.optJSONObject("product");
        JSONObject analysis = json.optJSONObject("analysis");

        String title = prod != null ? prod.optString("title", "منتج غير معروف") : "منتج غير معروف";
        String store = prod != null ? prod.optString("store", "متجر إلكتروني") : "متجر إلكتروني";
        String imageUrl = prod != null ? prod.optString("image", "") : "";
        double price = prod != null ? prod.optDouble("price", 0) : 0;

        String badge = analysis != null ? analysis.optString("badge", "سعر عادي") : "سعر عادي";
        double avg = analysis != null ? analysis.optDouble("average_price", price) : price;
        double min = analysis != null ? analysis.optDouble("lowest_price", analysis.optDouble("min_price", price)) : price;
        double max = analysis != null ? analysis.optDouble("highest_price", analysis.optDouble("max_price", price)) : price;
        String advice = analysis != null ? analysis.optString("advice", "") : "";

        tvStoreName.setText("🏪 " + store);
        tvProductTitle.setText(title);
        tvCurrentPrice.setText(String.format(Locale.US, "%.2f جنيه", price));
        tvMinPrice.setText(String.format(Locale.US, "أقل: %.0f", min));
        tvAvgPrice.setText(String.format(Locale.US, "متوسط: %.0f", avg));
        tvMaxPrice.setText(String.format(Locale.US, "أعلى: %.0f", max));
        tvAdvice.setText("💡 " + advice);

        int dealScore = analysis != null ? analysis.optInt("deal_score", -1) : -1;
        int coverage = analysis != null ? analysis.optInt("data_coverage", 0) : 0;
        int reliability = analysis != null ? analysis.optInt("data_reliability", 0) : 0;
        String scoreLabel = analysis != null ? analysis.optString("deal_score_label", "بانتظار بيانات إضافية") : "بانتظار بيانات إضافية";
        if (dealScore >= 0) {
            tvDealScore.setText("🎯 تقييم الصفقة: " + dealScore + "/100 — " + scoreLabel);
            scoreProgress.setProgress(Math.max(0, Math.min(100, dealScore)));
        } else {
            tvDealScore.setText("🎯 تقييم الصفقة: نجمع بيانات الأسعار");
            scoreProgress.setProgress(0);
        }
        boolean comparisonAvailable = analysis != null
                && analysis.optBoolean("store_comparison_available", false);
        String comparisonText = comparisonAvailable
                ? "مقارنة المتاجر متاحة"
                : "مقارنة المتاجر غير متاحة بعد";
        tvScoreConfidence.setText(
                "تغطية عوامل التحليل: " + coverage + "%"
                + " | موثوقية البيانات: " + reliability + "%"
                + " | " + comparisonText
        );

        tvBadge.setText(badge);
        if (badge.contains("وهمي") || badge.contains("مرتفع")
                || badge.contains("تحذير") || badge.contains("تحقق")
                || badge.contains("مشكوك") || badge.contains("انخفاض كبير")) {
            tvBadge.setBackgroundColor(Color.parseColor("#FFEBEE"));
            tvBadge.setTextColor(Color.parseColor("#C62828"));
        } else if (badge.contains("ممتاز") || badge.contains("حقيقي") || badge.contains("خطأ") || badge.contains("أقل") || badge.contains("صفقة")) {
            tvBadge.setBackgroundColor(Color.parseColor("#E8F5E9"));
            tvBadge.setTextColor(Color.parseColor("#2E7D32"));
        } else {
            tvBadge.setBackgroundColor(Color.parseColor("#FFF8E1"));
            tvBadge.setTextColor(Color.parseColor("#F57F17"));
        }

        if (!imageUrl.isEmpty() && !imageUrl.equals("null")) {
            Glide.with(this).load(imageUrl).placeholder(android.R.drawable.ic_menu_gallery).into(ivProductImage);
        } else {
            ivProductImage.setImageResource(android.R.drawable.ic_menu_gallery);
        }

        lastAnalyzedUrl = productUrl;
        lastShareSummary = "🎯 صائد العروض الذكي:\n📦 " + title + "\n💰 السعر: " + price + " ج (" + badge + ")" + (dealScore >= 0 ? "\n⭐ تقييم الصفقة: " + dealScore + "/100" : "") + "\n🔗 " + productUrl;
        JSONArray hist = json.optJSONArray("chart_history");
        List<Double> pts = new ArrayList<>();
        StringBuilder sb = new StringBuilder("📊 سجل القراءات الأخيرة:\n");
        if (hist != null) {
            int start = Math.max(0, hist.length() - 5);
            for (int i = 0; i < hist.length(); i++) {
                JSONObject hObj = hist.optJSONObject(i);
                if (hObj != null) {
                    double hp = hObj.optDouble("price", 0);
                    if (hp > 0) pts.add(hp);
                    if (i >= start) {
                        String dt = hObj.optString("date", "");
                        if (dt.length() > 16) dt = dt.substring(0, 16).replace("T", " ");
                        sb.append("• ").append(String.format(Locale.US, "%.2f ج", hp)).append(" (").append(dt).append(")\n");
                    }
                }
            }
        }
        if (chartView != null) chartView.setPrices(pts);
        if (tvHistoryLog != null) tvHistoryLog.setText(pts.isEmpty() ? "" : sb.toString().trim());
        int pid = json.optInt("product_id", -1);
        double tp = json.isNull("target_price") ? 0 : json.optDouble("target_price", 0);
        LinearLayout box = (LinearLayout) cardResult.getChildAt(0);
        View old = box.findViewWithTag("tbox"); if (old != null) box.removeView(old);
        LinearLayout tb = new LinearLayout(this); tb.setTag("tbox"); tb.setOrientation(LinearLayout.VERTICAL); tb.setPadding(22, 16, 22, 16);
        TextView tvT = new TextView(this);
        if (tp > 0 && price <= tp) { tb.setBackgroundColor(Color.parseColor("#E8F5E9")); tvT.setTextColor(Color.parseColor("#1B5E20")); tvT.setText(String.format(Locale.US, "🎉 السعر وصل للهدف! (%.2f ج)", tp)); }
        else if (tp > 0) { tb.setBackgroundColor(Color.parseColor("#FFF8E1")); tvT.setTextColor(Color.parseColor("#E65100")); tvT.setText(String.format(Locale.US, "🎯 الهدف: %.2f ج (متبقي %.2f ج)", tp, price - tp)); }
        else { tb.setBackgroundColor(Color.parseColor("#EEF2FF")); tvT.setTextColor(Color.parseColor("#1E3A8A")); tvT.setText("🎯 لم يُحدد سعر مستهدف بعد"); }
        tb.addView(tvT);
        if (pid > 0) {
            TextView ed = new TextView(this); ed.setText("✏️ تعديل السعر المستهدف"); ed.setTextColor(Color.parseColor("#1D4ED8")); ed.setPadding(0, 10, 0, 0);
            ed.setOnClickListener(v -> {
                EditText in = new EditText(this); in.setInputType(8194); if (tp > 0) in.setText(String.format(Locale.US, "%.0f", tp));
                new AlertDialog.Builder(this).setTitle("🎯 السعر المستهدف").setView(in).setPositiveButton("حفظ", (d, w) -> {
                    String s = in.getText().toString().trim(); Double nv = s.isEmpty() ? null : Double.parseDouble(s);
                    try {
                        JSONObject p = new JSONObject(); p.put("target_price", nv == null ? JSONObject.NULL : nv);
                        String u = prefs.getString("server_url", "http://127.0.0.1:8000") + "/api/products/" + pid + "/target";
                        client.newCall(new Request.Builder().url(u).patch(RequestBody.create(p.toString(), MediaType.parse("application/json"))).build()).enqueue(new Callback() {
                            @Override public void onFailure(Call c, IOException e) {}
                            @Override public void onResponse(Call c, Response r) { runOnUiThread(() -> { try { json.put("target_price", nv == null ? JSONObject.NULL : nv); displayResult(json, productUrl); } catch (Exception ignored) {} }); }
                        });
                    } catch (Exception ignored) {}
                }).setNegativeButton("إلغاء", null).show();
            });
            tb.addView(ed);
        }
        box.addView(tb, Math.min(3, box.getChildCount()));
        cardResult.setVisibility(View.VISIBLE);
    }

    private void loadWatchlist() {
        String baseUrl = prefs.getString("server_url", "http://127.0.0.1:8000");
        watchlistContainer.removeAllViews();
        TextView loading = new TextView(this);
        loading.setText("⏳ جاري تحميل قائمة المراقبة...");
        watchlistContainer.addView(loading);

        Request req = new Request.Builder().url(baseUrl + "/api/products").get().build();
        client.newCall(req).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                runOnUiThread(() -> loading.setText("❌ تعذر الاتصال بالسيرفر."));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String body = response.body() != null ? response.body().string() : "{}";
                runOnUiThread(() -> renderProductList(watchlistContainer, body, "products", true));
            }
        });
    }

    private void loadDeals() {
        String baseUrl = prefs.getString("server_url", "http://127.0.0.1:8000");
        dealsContainer.removeAllViews();
        TextView loading = new TextView(this);
        loading.setText("⏳ جاري البحث عن أقوى العروض...");
        dealsContainer.addView(loading);

        Request req = new Request.Builder().url(baseUrl + "/api/deals").get().build();
        client.newCall(req).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                runOnUiThread(() -> loading.setText("❌ تعذر الاتصال بالسيرفر."));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String body = response.body() != null ? response.body().string() : "{}";
                runOnUiThread(() -> renderProductList(dealsContainer, body, "deals", false));
            }
        });
    }
    private void renderProductList(LinearLayout container, String jsonStr, String arrayKey, boolean allowDelete) {
        container.removeAllViews();
        try {
            JSONArray arr = new JSONObject(jsonStr).optJSONArray(arrayKey);
            if (arr == null || arr.length() == 0) {
                TextView empty = new TextView(this);
                empty.setText(allowDelete ? "لا توجد منتجات في قائمة المراقبة حالياً." : "لا توجد انخفاضات في الأسعار بعد، استمر بالمراقبة!");
                empty.setPadding(16, 32, 16, 32);
                container.addView(empty);
                return;
            }

            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.getJSONObject(i);
                int id = item.optInt("id");
                String title = item.optString("title", "منتج");
                String store = item.optString("store", "");
                String img = item.optString("image", "");
                String url = item.optString("url", "");
                double price = item.optDouble("current_price", 0);
                double maxPrice = item.optDouble("max_price", price);
                int dealScore = item.optInt("deal_score", -1);
                int scoreCoverage = item.optInt("data_coverage", 0);
                int scoreReliability = item.optInt("data_reliability", 0);
                String scoreLabel = item.optString(
                        "deal_score_label", "بانتظار بيانات إضافية");
                String analysisBadge = item.optString("analysis_badge", "");
                String analysisStatus = item.optString("analysis_status", "");

                MaterialCardView card = new MaterialCardView(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, 0, 0, 20);
                card.setLayoutParams(lp);
                card.setRadius(28f);
                card.setCardElevation(3f);
                card.setCardBackgroundColor(Color.WHITE);

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(24, 24, 24, 24);

                ImageView iv = new ImageView(this);
                iv.setLayoutParams(new LinearLayout.LayoutParams(150, 150));
                if (!img.isEmpty() && !img.equals("null")) {
                    Glide.with(this).load(img).placeholder(android.R.drawable.ic_menu_gallery).into(iv);
                } else {
                    iv.setImageResource(android.R.drawable.ic_menu_gallery);
                }

                LinearLayout info = new LinearLayout(this);
                info.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                infoLp.setMargins(20, 0, 20, 0);
                info.setLayoutParams(infoLp);

                TextView tvT = new TextView(this);
                tvT.setText(title);
                tvT.setMaxLines(2);
                tvT.setTextColor(Color.BLACK);
                tvT.setTextSize(14f);

                TextView tvP = new TextView(this);
                String priceLine = String.format(Locale.US, "💰 %.2f ج (%s)", price, store);
                if (maxPrice > price) {
                    priceLine += String.format(Locale.US, "\n🔥 انخفض من %.0f ج!", maxPrice);
                    tvP.setTextColor(Color.parseColor("#2E7D32"));
                } else {
                    tvP.setTextColor(Color.parseColor("#1A237E"));
                }
                tvP.setText(priceLine);
                tvP.setTextSize(13f);

                info.addView(tvT);
                info.addView(tvP);

                if (!analysisBadge.isEmpty()) {
                    TextView tvStatus = new TextView(this);
                    tvStatus.setText(analysisBadge);
                    tvStatus.setTextSize(12f);
                    tvStatus.setPadding(10, 6, 10, 6);

                    if ("PRICE_GLITCH".equals(analysisStatus)
                            || "FAKE_DISCOUNT_SUSPECTED".equals(analysisStatus)) {
                        tvStatus.setTextColor(Color.parseColor("#C62828"));
                        tvStatus.setBackgroundColor(Color.parseColor("#FFEBEE"));
                    } else if ("REAL_DEAL".equals(analysisStatus)) {
                        tvStatus.setTextColor(Color.parseColor("#2E7D32"));
                        tvStatus.setBackgroundColor(Color.parseColor("#E8F5E9"));
                    } else {
                        tvStatus.setTextColor(Color.parseColor("#F57F17"));
                        tvStatus.setBackgroundColor(Color.parseColor("#FFF8E1"));
                    }

                    info.addView(tvStatus);
                }

                TextView tvScore = new TextView(this);
                tvScore.setTextSize(12f);
                if (dealScore >= 0) {
                    tvScore.setText("🎯 تقييم الصفقة: " + dealScore
                            + "/100 — " + scoreLabel
                            + "\nتغطية العوامل: " + scoreCoverage + "%"
                            + " | موثوقية: " + scoreReliability + "%");
                    tvScore.setTextColor(dealScore >= 75
                            ? Color.parseColor("#2E7D32")
                            : dealScore >= 50
                            ? Color.parseColor("#EF6C00")
                            : Color.parseColor("#455A64"));
                } else {
                    tvScore.setText("🎯 تقييم الصفقة: نجمع بيانات الأسعار"
                            + "\nتغطية العوامل: " + scoreCoverage + "%"
                            + " | موثوقية: " + scoreReliability + "%");
                    tvScore.setTextColor(Color.parseColor("#455A64"));
                }
                info.addView(tvScore);

                TextView btnCompare = new TextView(this);
                btnCompare.setText("⚖️ مقارنة الأسعار بين المتاجر");
                btnCompare.setTextSize(13f);
                btnCompare.setTextColor(Color.parseColor("#1565C0"));
                btnCompare.setPadding(0, 14, 0, 6);
                btnCompare.setOnClickListener(v -> loadComparison(id));
                info.addView(btnCompare);

                row.addView(iv);
                row.addView(info);

                if (allowDelete) {
                    TextView btnDel = new TextView(this);
                    btnDel.setText("🗑️");
                    btnDel.setTextSize(18f);
                    btnDel.setPadding(16, 16, 16, 16);
                    btnDel.setOnClickListener(v -> deleteProductFromServer(id));
                    row.addView(btnDel);
                }

                card.addView(row);
                card.setOnClickListener(v -> {
                    bottomNav.setSelectedItemId(R.id.nav_scan);
                    etProductUrl.setText(url);
                    sendAnalyzeRequest();
                });

                container.addView(card);
            }
        } catch (Exception e) {
            TextView err = new TextView(this);
            err.setText("خطأ في العرض: " + e.getMessage());
            container.addView(err);
        }
    }


    private void loadComparison(int productId) {
        String baseUrl = prefs.getString("server_url", "http://127.0.0.1:8000");
        Toast.makeText(this, "جاري مقارنة الأسعار...", Toast.LENGTH_SHORT).show();

        Request req = new Request.Builder()
                .url(baseUrl + "/api/products/" + productId + "/comparison?live=true")
                .get()
                .build();

        client.newCall(req).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                runOnUiThread(() -> Toast.makeText(
                        MainActivity.this,
                        "تعذر تحميل مقارنة الأسعار",
                        Toast.LENGTH_LONG
                ).show());
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String body = response.body() != null ? response.body().string() : "{}";
                if (!response.isSuccessful()) {
                    runOnUiThread(() -> Toast.makeText(
                            MainActivity.this,
                            "فشل تحميل المقارنة: " + response.code(),
                            Toast.LENGTH_LONG
                    ).show());
                    return;
                }

                try {
                    JSONObject result = new JSONObject(body);
                    runOnUiThread(() -> showComparisonDialog(result));
                } catch (Exception e) {
                    runOnUiThread(() -> Toast.makeText(
                            MainActivity.this,
                            "استجابة المقارنة غير صالحة",
                            Toast.LENGTH_LONG
                    ).show());
                }
            }
        });
    }

    private void showComparisonDialog(JSONObject data) {
        JSONArray items = data.optJSONArray("items");
        if (items == null || items.length() == 0) {
            Toast.makeText(this, "لا توجد بيانات مقارنة متاحة", Toast.LENGTH_SHORT).show();
            return;
        }

        int currentProductId = data.optInt("product_id", -1);
        JSONObject cheapest = data.optJSONObject("cheapest");
        int cheapestId = cheapest != null ? cheapest.optInt("product_id", -1) : -1;

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(28, 16, 28, 16);
        scroll.addView(content);

        TextView scope = new TextView(this);
        JSONArray matches = data.optJSONArray("matches");
        int matchCount = matches != null ? matches.length() : 0;
        boolean liveSearch = data.optBoolean("live_search", false);

        scope.setText(
                "عدد المنتجات المتطابقة: " + matchCount
                + "\\nنطاق المقارنة: المتاجر المصرية المباشرة + قائمة المراقبة"
                + (liveSearch ? "\\nالبحث المباشر في المتاجر: متاح"
                              : "\\nالبحث المباشر في المتاجر: غير مفعّل حاليًا")
                + "\\nاضغط على أي نتيجة لفتح صفحة المتجر."
        );
        scope.setTextSize(13f);
        scope.setTextColor(Color.DKGRAY);
        scope.setPadding(0, 0, 0, 18);
        content.addView(scope);

        if (matchCount == 0) {
            TextView noMatches = new TextView(this);
            noMatches.setText(
                    "لم نعثر على منتج مطابق آخر في قائمة المراقبة.\\n"
                    + "المنتج الحالي ظاهر بالأسفل، ويمكنك إضافة منتجات من متاجر أخرى "
                    + "إلى القائمة لتوسيع المقارنة."
            );
            noMatches.setTextSize(14f);
            noMatches.setTextColor(Color.parseColor("#EF6C00"));
            noMatches.setPadding(16, 18, 16, 18);
            content.addView(noMatches);
        }

        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;

            int itemId = item.optInt("product_id", -1);
            String title = item.optString("title", "منتج");
            String store = item.optString("store", "متجر غير معروف");
            String url = item.optString("url", "");
            double price = item.optDouble("price", -1);
            int similarity = item.optInt("similarity", 0);

            TextView line = new TextView(this);
            StringBuilder label = new StringBuilder();

            if (itemId == currentProductId) label.append("📌 المنتج الحالي\n");
            if (itemId == cheapestId) label.append("🏆 الأرخص حاليًا\n");

            label.append(store).append("\n").append(title).append("\n");
            label.append(price >= 0
                    ? String.format(Locale.US, "💰 %.2f جنيه", price)
                    : "السعر غير متاح");

            if (itemId != currentProductId) {
                label.append("\nنسبة تطابق الاسم: ").append(similarity).append("%");
            }
            label.append("\nاضغط لفتح المتجر");

            line.setText(label.toString());
            line.setTextSize(14f);
            line.setTextColor(itemId == cheapestId
                    ? Color.parseColor("#2E7D32") : Color.BLACK);
            line.setPadding(18, 18, 18, 18);
            line.setBackgroundColor(itemId == cheapestId
                    ? Color.parseColor("#E8F5E9") : Color.parseColor("#F5F5F5"));

            LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            lineParams.setMargins(0, 0, 0, 14);
            line.setLayoutParams(lineParams);

            line.setOnClickListener(v -> {
                if (url.startsWith("https://") || url.startsWith("http://")) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    } catch (Exception e) {
                        Toast.makeText(this, "تعذر فتح رابط المتجر", Toast.LENGTH_SHORT).show();
                    }
                } else {
                    Toast.makeText(this, "رابط المتجر غير صالح", Toast.LENGTH_SHORT).show();
                }
            });
            content.addView(line);
        }

        new AlertDialog.Builder(this)
                .setTitle("⚖️ مقارنة أسعار المتاجر")
                .setView(scroll)
                .setPositiveButton("إغلاق", null)
                .show();
    }

    private void deleteProductFromServer(int productId) {
        String baseUrl = prefs.getString("server_url", "http://127.0.0.1:8000");
        Request req = new Request.Builder().url(baseUrl + "/api/products/" + productId).delete().build();
        client.newCall(req).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "فشل الحذف", Toast.LENGTH_SHORT).show());
            }

            @Override
            public void onResponse(Call call, Response response) {
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "تم حذف المنتج من المراقبة 🗑️", Toast.LENGTH_SHORT).show();
                    loadWatchlist();
                });
            }
        });
    }

    private void showLiveSearchDialog() {
        EditText qInput = new EditText(this);
        qInput.setHint("اكتب اسم المنتج للبحث");
        qInput.setPadding(48, 32, 48, 24);
        new AlertDialog.Builder(this).setTitle("🔎 بحث مباشر في المتاجر").setView(qInput).setPositiveButton("بحث", (d, w) -> {
            String q = qInput.getText().toString().trim();
            if (q.length() >= 2) executeLiveSearch(q);
        }).setNegativeButton("إلغاء", null).show();
    }

    private void executeLiveSearch(String query) {
        String baseUrl = prefs.getString("server_url", "http://127.0.0.1:8000");
        Toast.makeText(this, "جاري البحث...", Toast.LENGTH_SHORT).show();
        try {
            String url = baseUrl + "/api/search?limit=15&q=" + URLEncoder.encode(query, "UTF-8");
            client.newCall(new Request.Builder().url(url).get().build()).enqueue(new Callback() {
                @Override public void onFailure(Call call, IOException e) { runOnUiThread(() -> Toast.makeText(MainActivity.this, "تعذر الاتصال بالسيرفر", Toast.LENGTH_SHORT).show()); }
                @Override public void onResponse(Call call, Response response) throws IOException {
                    String body = response.body() != null ? response.body().string() : "{}";
                    runOnUiThread(() -> {
                        try {
                            JSONArray arr = new JSONObject(body).optJSONArray("results");
                            if (arr == null || arr.length() == 0) { Toast.makeText(MainActivity.this, "لا توجد نتائج", Toast.LENGTH_SHORT).show(); return; }
                            ScrollView sv = new ScrollView(MainActivity.this); sv.setBackgroundColor(Color.parseColor("#F1F5F9"));
                            LinearLayout box = new LinearLayout(MainActivity.this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(20, 16, 20, 16); sv.addView(box);
                            AlertDialog dlg = new AlertDialog.Builder(MainActivity.this).setTitle("نتائج البحث (" + arr.length() + ")").setView(sv).setPositiveButton("إغلاق", null).create();
                            for (int i = 0; i < arr.length(); i++) {
                                JSONObject it = arr.getJSONObject(i); String pUrl = it.optString("url", ""), pImg = it.optString("image", "");
                                LinearLayout row = new LinearLayout(MainActivity.this); row.setOrientation(LinearLayout.HORIZONTAL); row.setPadding(18, 18, 18, 18); row.setBackgroundColor(Color.WHITE);
                                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2); rlp.setMargins(0, 0, 0, 12); row.setLayoutParams(rlp);
                                ImageView iv = new ImageView(MainActivity.this); LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(140, 140); ilp.setMargins(0, 0, 16, 0); iv.setLayoutParams(ilp);
                                if (!pImg.isEmpty() && !pImg.equals("null")) Glide.with(MainActivity.this).load(pImg).into(iv); else iv.setImageResource(android.R.drawable.ic_menu_gallery);
                                row.addView(iv);
                                TextView tv = new TextView(MainActivity.this); tv.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
                                tv.setTextColor(Color.parseColor("#111827")); tv.setTextSize(13.5f);
                                tv.setText("🏪 " + it.optString("store") + "\n" + it.optString("title") + "\n💰 " + it.optDouble("price", 0) + " ج • 👆 اضغط للمراقبة");
                                row.addView(tv);
                                row.setOnClickListener(v -> { dlg.dismiss(); etProductUrl.setText(pUrl); sendAnalyzeRequest(); });
                                box.addView(row);
                            }
                            dlg.show();
                        } catch (Exception ex) { Toast.makeText(MainActivity.this, "خطأ في النتائج", Toast.LENGTH_SHORT).show(); }
                    });
                }
            });
        } catch (Exception ignored) {}
    }

    private void loadAlertsDialog() {
        String baseUrl = prefs.getString("server_url", "http://127.0.0.1:8000");
        client.newCall(new Request.Builder().url(baseUrl + "/api/alerts").get().build()).enqueue(new Callback() {
            @Override public void onFailure(Call call, IOException e) { runOnUiThread(() -> Toast.makeText(MainActivity.this, "تعذر تحميل التنبيهات", Toast.LENGTH_SHORT).show()); }
            @Override public void onResponse(Call call, Response response) throws IOException {
                String body = response.body() != null ? response.body().string() : "{}";
                runOnUiThread(() -> {
                    try {
                        JSONArray arr = new JSONObject(body).optJSONArray("alerts");
                        if (arr == null || arr.length() == 0) { Toast.makeText(MainActivity.this, "لا توجد تنبيهات مسجلة", Toast.LENGTH_SHORT).show(); return; }
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject a = arr.getJSONObject(i);
                            sb.append("🔻 ").append(a.optString("title")).append("\nمن ").append(a.optDouble("old_price")).append(" إلى ").append(a.optDouble("new_price")).append(" ج\n").append(a.optString("created_at")).append("\n---\n");
                        }
                        new AlertDialog.Builder(MainActivity.this).setTitle("🔔 سجل التنبيهات").setMessage(sb.toString()).setPositiveButton("إغلاق", null).show();
                    } catch (Exception ex) { Toast.makeText(MainActivity.this, "خطأ في التنبيهات", Toast.LENGTH_SHORT).show(); }
                });
            }
        });
    }

}
