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
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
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
    private TextView tvStatus, tvStoreName, tvBadge, tvProductTitle, tvCurrentPrice, tvMinPrice, tvAvgPrice, tvMaxPrice, tvAdvice, btnClearHistory;
    private ImageView ivProductImage;
    private MaterialCardView cardResult;
    private LinearLayout layoutHistorySection, historyContainer;

    private SharedPreferences prefs;
    private String lastAnalyzedUrl = "";
    private String lastShareSummary = "";

    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            setContentView(R.layout.activity_main);
            prefs = getSharedPreferences("PriceHunterPrefs", MODE_PRIVATE);
            initViews();
            setupListeners();
            renderHistory();
            handleIncomingShareIntent(getIntent());
        } catch (Throwable t) {
            TextView errTv = new TextView(this);
            errTv.setText("CRASH:\n" + android.util.Log.getStackTraceString(t));
            errTv.setTextIsSelectable(true);
            errTv.setPadding(32, 64, 32, 32);
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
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

        layoutHistorySection = findViewById(R.id.layoutHistorySection);
        historyContainer = findViewById(R.id.historyContainer);
        btnClearHistory = findViewById(R.id.btnClearHistory);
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

        btnClearHistory.setOnClickListener(v -> {
            prefs.edit().remove("history_list").apply();
            renderHistory();
        });
    }

    private void showServerDialog() {
        String currentServer = prefs.getString("server_url", "http://127.0.0.1:8000");
        EditText input = new EditText(this);
        input.setText(currentServer);
        input.setPadding(48, 32, 48, 32);

        new AlertDialog.Builder(this)
                .setTitle("⚙️ إعدادات السيرفر")
                .setMessage("أدخل رابط سيرفر FastAPI:")
                .setView(input)
                .setPositiveButton("حفظ", (dialog, which) -> {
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
                String extractedUrl = extractUrl(sharedText);
                etProductUrl.setText(extractedUrl != null ? extractedUrl : sharedText.trim());
                Toast.makeText(this, "تم استلام الرابط جاهز للفحص 🔗", Toast.LENGTH_SHORT).show();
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

        setLoadingState(true);
        tvStatus.setVisibility(View.GONE);
        cardResult.setVisibility(View.GONE);

        try {
            JSONObject bodyJson = new JSONObject();
            bodyJson.put("url", productUrl);
            if (!targetStr.isEmpty()) {
                bodyJson.put("target_price", Double.parseDouble(targetStr));
            }

            RequestBody body = RequestBody.create(bodyJson.toString(), MediaType.get("application/json; charset=utf-8"));
            Request request = new Request.Builder().url(baseUrl + "/api/analyze-and-track").post(body).build();

            client.newCall(request).enqueue(new Callback() {
                @Override
                public void onFailure(Call call, IOException e) {
                    runOnUiThread(() -> {
                        setLoadingState(false);
                        showError("❌ تعذر الاتصال بالسيرفر (" + baseUrl + ")\nتأكد من تشغيل السيرفر ثم حاول مجدداً.");
                    });
                }

                @Override
                public void onResponse(Call call, Response response) throws IOException {
                    String respStr = response.body() != null ? response.body().string() : "";
                    runOnUiThread(() -> {
                        setLoadingState(false);
                        if (!response.isSuccessful()) {
                            showError("⚠️ خطأ من السيرفر (" + response.code() + "):\n" + respStr);
                            return;
                        }
                        try {
                            JSONObject json = new JSONObject(respStr);
                            displayResult(json, productUrl);
                            saveToHistory(json, productUrl);
                        } catch (Exception ex) {
                            showError("❌ خطأ في قراءة البيانات:\n" + ex.getMessage());
                        }
                    });
                }
            });
        } catch (Exception e) {
            setLoadingState(false);
            showError("❌ خطأ في الطلب:\n" + e.getMessage());
        }
    }
    private void displayResult(JSONObject json, String productUrl) {
        JSONObject prod = json.optJSONObject("product");
        JSONObject analysis = json.optJSONObject("analysis");

        String title = prod != null ? prod.optString("title", "منتج غير معروف") : "منتج غير معروف";
        String store = prod != null ? prod.optString("store", "متجر إلكتروني") : "متجر إلكتروني";
        String imageUrl = prod != null ? prod.optString("image_url", "") : "";
        if (imageUrl.isEmpty() && prod != null) imageUrl = prod.optString("image", "");
        double price = prod != null ? prod.optDouble("price", 0) : 0;

        String badge = analysis != null ? analysis.optString("badge", "سعر عادي") : "سعر عادي";
        double avg = analysis != null ? analysis.optDouble("average_price", price) : price;
        double min = analysis != null ? analysis.optDouble("min_price", price) : price;
        double max = analysis != null ? analysis.optDouble("max_price", price) : price;
        String advice = analysis != null ? analysis.optString("advice", "") : "";

        tvStoreName.setText("🏪 " + store);
        tvProductTitle.setText(title);
        tvCurrentPrice.setText(String.format(Locale.US, "%.2f جنيه", price));
        tvMinPrice.setText(String.format(Locale.US, "أقل: %.0f", min));
        tvAvgPrice.setText(String.format(Locale.US, "متوسط: %.0f", avg));
        tvMaxPrice.setText(String.format(Locale.US, "أعلى: %.0f", max));
        tvAdvice.setText("💡 " + advice);

        tvBadge.setText(badge);
        if (badge.contains("وهمي") || badge.contains("مرتفع") || badge.contains("تحذير")) {
            tvBadge.setBackgroundColor(Color.parseColor("#FFEBEE"));
            tvBadge.setTextColor(Color.parseColor("#C62828"));
        } else if (badge.contains("ممتاز") || badge.contains("حقيقي") || badge.contains("خطأ") || badge.contains("أقل")) {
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
        lastShareSummary = "🎯 صائد العروض الذكي:\n📦 " + title + "\n💰 السعر: " + price + " ج (" + badge + ")\n🔗 " + productUrl;
        cardResult.setVisibility(View.VISIBLE);
    }

    private void saveToHistory(JSONObject json, String url) {
        try {
            JSONObject prod = json.optJSONObject("product");
            JSONObject analysis = json.optJSONObject("analysis");
            if (prod == null) return;

            JSONObject item = new JSONObject();
            item.put("title", prod.optString("title", "منتج"));
            item.put("price", prod.optDouble("price", 0));
            item.put("badge", analysis != null ? analysis.optString("badge", "-") : "-");
            item.put("url", url);

            JSONArray arr = new JSONArray(prefs.getString("history_list", "[]"));
            JSONArray updated = new JSONArray();
            updated.put(item);

            for (int i = 0; i < arr.length() && updated.length() < 8; i++) {
                JSONObject existing = arr.getJSONObject(i);
                if (!existing.optString("url").equals(url)) updated.put(existing);
            }
            prefs.edit().putString("history_list", updated.toString()).apply();
            renderHistory();
        } catch (Exception ignored) {}
    }

    private void renderHistory() {
        try {
            JSONArray arr = new JSONArray(prefs.getString("history_list", "[]"));
            historyContainer.removeAllViews();
            if (arr.length() == 0) {
                layoutHistorySection.setVisibility(View.GONE);
                return;
            }
            layoutHistorySection.setVisibility(View.VISIBLE);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.getJSONObject(i);
                MaterialCardView card = new MaterialCardView(this);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                params.setMargins(0, 0, 0, 16);
                card.setLayoutParams(params);
                card.setRadius(24f);
                card.setCardElevation(2f);
                card.setCardBackgroundColor(Color.WHITE);

                TextView tv = new TextView(this);
                tv.setPadding(32, 24, 32, 24);
                tv.setText("📦 " + item.optString("title") + "\n💰 " + item.optDouble("price") + " ج  |  🏷️ " + item.optString("badge"));
                tv.setTextColor(Color.parseColor("#263238"));
                tv.setTextSize(13f);
                tv.setMaxLines(2);

                String url = item.optString("url");
                card.addView(tv);
                card.setOnClickListener(v -> {
                    etProductUrl.setText(url);
                    sendAnalyzeRequest();
                });
                historyContainer.addView(card);
            }
        } catch (Exception ignored) {}
    }

    private void setLoadingState(boolean isLoading) {
        btnAnalyze.setEnabled(!isLoading);
        btnAnalyze.setText(isLoading ? "جاري التحليل..." : "🔍 فحص وتحليل السعر الآن");
        progressBar.setVisibility(isLoading ? View.VISIBLE : View.GONE);
    }

    private void showError(String msg) {
        tvStatus.setText(msg);
        tvStatus.setVisibility(View.VISIBLE);
    }
}
