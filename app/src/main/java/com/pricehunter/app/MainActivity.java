package com.pricehunter.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONObject;

import java.io.IOException;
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

    private EditText etServerUrl, etProductUrl, etTargetPrice;
    private Button btnAnalyze;
    private TextView tvResult;
    private final OkHttpClient client = new OkHttpClient();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etServerUrl = findViewById(R.id.etServerUrl);
        etProductUrl = findViewById(R.id.etProductUrl);
        etTargetPrice = findViewById(R.id.etTargetPrice);
        btnAnalyze = findViewById(R.id.btnAnalyze);
        tvResult = findViewById(R.id.tvResult);

        handleIncomingShareIntent(getIntent());

        btnAnalyze.setOnClickListener(v -> sendAnalyzeRequest());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIncomingShareIntent(intent);
    }

    private void handleIncomingShareIntent(Intent intent) {
        if (intent != null && Intent.ACTION_SEND.equals(intent.getAction()) && "text/plain".equals(intent.getType())) {
            String sharedText = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (sharedText != null) {
                String extractedUrl = extractUrl(sharedText);
                etProductUrl.setText(extractedUrl != null ? extractedUrl : sharedText.trim());
                Toast.makeText(this, "تم استلام الرابط بنجاح", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private String extractUrl(String text) {
        Matcher matcher = Pattern.compile("https?://\\S+").matcher(text);
        return matcher.find() ? matcher.group() : null;
    }

    private void sendAnalyzeRequest() {
        String baseUrl = etServerUrl.getText().toString().trim().replaceAll("/+$", "");
        String productUrl = etProductUrl.getText().toString().trim();
        String targetStr = etTargetPrice.getText().toString().trim();

        if (baseUrl.isEmpty() || productUrl.isEmpty()) {
            Toast.makeText(this, "أدخل رابط السيرفر ورابط المنتج", Toast.LENGTH_SHORT).show();
            return;
        }

        btnAnalyze.setEnabled(false);
        tvResult.setText("جاري سحب البيانات وتحليل السعر...");

        try {
            JSONObject bodyJson = new JSONObject();
            bodyJson.put("url", productUrl);
            if (!targetStr.isEmpty()) {
                bodyJson.put("target_price", Double.parseDouble(targetStr));
            }

            RequestBody body = RequestBody.create(
                    bodyJson.toString(),
                    MediaType.get("application/json; charset=utf-8")
            );

            Request request = new Request.Builder()
                    .url(baseUrl + "/api/analyze-and-track")
                    .post(body)
                    .build();

            client.newCall(request).enqueue(new Callback() {
                @Override
                public void onFailure(Call call, IOException e) {
                    runOnUiThread(() -> {
                        btnAnalyze.setEnabled(true);
                        tvResult.setText("فشل الاتصال بالسيرفر:\n" + e.getMessage());
                    });
                }

                @Override
                public void onResponse(Call call, Response response) throws IOException {
                    String respStr = response.body() != null ? response.body().string() : "";
                    runOnUiThread(() -> {
                        btnAnalyze.setEnabled(true);
                        if (!response.isSuccessful()) {
                            tvResult.setText("خطأ من السيرفر (" + response.code() + "):\n" + respStr);
                            return;
                        }
                        try {
                            JSONObject json = new JSONObject(respStr);
                            JSONObject prod = json.optJSONObject("product");
                            JSONObject analysis = json.optJSONObject("analysis");

                            String title = prod != null ? prod.optString("title", "-") : "-";
                            String store = prod != null ? prod.optString("store", "-") : "-";
                            double price = prod != null ? prod.optDouble("price", 0) : 0;

                            String badge = analysis != null ? analysis.optString("badge", "-") : "-";
                            double avg = analysis != null ? analysis.optDouble("average_price", 0) : 0;
                            String advice = analysis != null ? analysis.optString("advice", "-") : "-";

                            String formatted = "المتجر: " + store + "\n"
                                    + "المنتج: " + title + "\n"
                                    + "السعر الحالي: " + price + " جنيه\n"
                                    + "التقييم: " + badge + "\n"
                                    + "متوسط السعر: " + avg + " جنيه\n"
                                    + "النصيحة: " + advice;

                            tvResult.setText(formatted);
                        } catch (Exception ex) {
                            tvResult.setText("خطأ في قراءة البيانات:\n" + ex.getMessage());
                        }
                    });
                }
            });

        } catch (Exception e) {
            btnAnalyze.setEnabled(true);
            tvResult.setText("خطأ في تجهيز الطلب:\n" + e.getMessage());
        }
    }
}
