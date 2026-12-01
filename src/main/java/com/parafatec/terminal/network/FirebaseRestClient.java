package com.parafatec.terminal.network;

import android.content.Context;
import android.content.SharedPreferences;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.FormBody;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class FirebaseRestClient {
    private static final String FIREBASE_URL = "https://firestore.googleapis.com/v1/projects/ParaFatec-smartparking/databases/(default)/documents/";
    private static final String API_KEY = "YOUR_API_KEY";
    private static final String IDENTITY_URL = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + API_KEY;
    private static final String REFRESH_TOKEN_URL = "https://securetoken.googleapis.com/v1/token?key=" + API_KEY;
    
    private static FirebaseRestClient instance;
    private OkHttpClient client;
    private Gson gson;
    private Context context;
    private boolean isDemoMode = false;
    private String idToken = "";
    private String refreshToken = "";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    public interface AuthRetryCallback {
        void onSuccess(String body);
        void onFailure(int code, String error);
    }

    private FirebaseRestClient(Context ctx) {
        this.context = ctx.getApplicationContext();
        try {
            okhttp3.OkHttpClient.Builder builder = new okhttp3.OkHttpClient.Builder();
            builder.sslSocketFactory(new TLSSocketFactory());
            
            okhttp3.ConnectionSpec spec = new okhttp3.ConnectionSpec.Builder(okhttp3.ConnectionSpec.MODERN_TLS)
                .tlsVersions(okhttp3.TlsVersion.TLS_1_2)
                .build();
            builder.connectionSpecs(java.util.Collections.singletonList(spec));
            
            client = builder.build();
            gson = new Gson();
            android.util.Log.i("FirebaseRestClient", "TLSSocketFactory initialized successfully.");
        } catch (Exception e) {
            android.util.Log.e("FirebaseRestClient", "FAILED to initialize TLSSocketFactory. Falling back to default client.", e);
            client = new OkHttpClient();
            gson = new Gson();
        }
        SharedPreferences prefs = context.getSharedPreferences("TerminalPrefs", Context.MODE_PRIVATE);
        this.idToken = com.parafatec.terminal.util.SecurityUtils.decrypt(prefs.getString("idToken", ""));
        this.refreshToken = com.parafatec.terminal.util.SecurityUtils.decrypt(prefs.getString("refreshToken", ""));
        this.isDemoMode = prefs.getBoolean("isDemoMode", false);
    }
    
    public static synchronized FirebaseRestClient getInstance(Context ctx) {
        if (instance == null) {
            instance = new FirebaseRestClient(ctx);
        }
        return instance;
    }
    
    public void setDemoMode(boolean demo) {
        this.isDemoMode = demo;
        context.getSharedPreferences("TerminalPrefs", Context.MODE_PRIVATE)
            .edit().putBoolean("isDemoMode", demo).apply();
    }
    
    public OkHttpClient getOkHttpClient() {
        return client;
    }
    
    public void signIn(String email, String password, okhttp3.Callback callback) {
        String json = "{\"email\":\"" + email + "\", \"password\":\"" + password + "\", \"returnSecureToken\":true}";
        RequestBody body = RequestBody.create(JSON, json);
        Request request = new Request.Builder().url(IDENTITY_URL).post(body).build();
        client.newCall(request).enqueue(callback);
    }
    
    public void parseAndSaveTokens(String jsonResponse) {
        try {
            JsonObject obj = gson.fromJson(jsonResponse, JsonObject.class);
            if (obj != null && (obj.has("idToken") || obj.has("id_token"))) {
                this.idToken = obj.has("idToken") ? obj.get("idToken").getAsString() : obj.get("id_token").getAsString();
                if (obj.has("refreshToken")) this.refreshToken = obj.get("refreshToken").getAsString();
                else if (obj.has("refresh_token")) this.refreshToken = obj.get("refresh_token").getAsString();
                
                context.getSharedPreferences("TerminalPrefs", Context.MODE_PRIVATE)
                    .edit()
                    .putString("idToken", com.parafatec.terminal.util.SecurityUtils.encrypt(this.idToken))
                    .putString("refreshToken", com.parafatec.terminal.util.SecurityUtils.encrypt(this.refreshToken))
                    .apply();
                android.util.Log.i("FirebaseRestClient", "Tokens saved successfully.");
            }
        } catch (Exception e) {
            android.util.Log.e("FirebaseRestClient", "Error parsing tokens", e);
        }
    }

    public void refreshIdToken(final Callback callback) {
        if (refreshToken == null || refreshToken.isEmpty()) {
            callback.onFailure(null, new IOException("No refresh token available."));
            return;
        }

        RequestBody body = new FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", refreshToken)
                .build();

        Request request = new Request.Builder()
                .url(REFRESH_TOKEN_URL)
                .post(body)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                callback.onFailure(call, e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (response.isSuccessful()) {
                    String bodyStr = response.body().string();
                    parseAndSaveTokens(bodyStr);
                    callback.onResponse(call, response);
                } else {
                    callback.onFailure(call, new IOException("Failed to refresh token: " + response.code()));
                }
            }
        });
    }

    // --- WRAPPERS COM RETRY AUTOMÁTICO ---
    
    public void authenticatedPost(final String url, final String json, final AuthRetryCallback callback) {
        executeRequest("POST", url, json, true, callback);
    }

    public void authenticatedPatch(final String url, final String json, final AuthRetryCallback callback) {
        executeRequest("PATCH", url, json, true, callback);
    }

    public void authenticatedGet(final String url, final AuthRetryCallback callback) {
        executeRequest("GET", url, null, true, callback);
    }

    private void executeRequest(final String method, final String url, final String json, final boolean allowRetry, final AuthRetryCallback callback) {
        Request.Builder rb = new Request.Builder().url(url);
        if (!idToken.isEmpty()) rb.addHeader("Authorization", "Bearer " + idToken);
        
        if (method.equals("POST")) rb.post(RequestBody.create(JSON, json));
        else if (method.equals("PATCH")) rb.patch(RequestBody.create(JSON, json));
        else if (method.equals("GET")) rb.get();

        client.newCall(rb.build()).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                callback.onFailure(-1, "Erro de conexão: " + e.getMessage());
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                final int code = response.code();
                final String body = response.body().string();
                response.close();

                if (code == 401 && allowRetry) {
                    android.util.Log.w("FirebaseRestClient", "401 detected on " + method + ", refreshing token...");
                    refreshIdToken(new Callback() {
                        @Override
                        public void onFailure(Call c, IOException e) { callback.onFailure(401, "Sessão expirada e falha na renovação."); }
                        @Override
                        public void onResponse(Call c, Response r) throws IOException {
                            if (r.isSuccessful()) {
                                r.close();
                                executeRequest(method, url, json, false, callback);
                            } else {
                                r.close();
                                callback.onFailure(401, "Sessão expirada.");
                            }
                        }
                    });
                } else if (response.isSuccessful()) {
                    callback.onSuccess(body);
                } else {
                    callback.onFailure(code, body);
                }
            }
        });
    }

    // --- MÉTODOS DE NEGÓCIO ATUALIZADOS ---

    public void findMensalistaByToken(String token, AuthRetryCallback callback) {
        String collSuffix = isDemoMode ? "_demo" : "";
        String url = FIREBASE_URL + ":runQuery";
        String query = "{\"structuredQuery\": {\"from\": [{\"collectionId\": \"mensalistas" + collSuffix + "\"}], \"where\": {\"fieldFilter\": {\"field\": {\"fieldPath\": \"qrToken\"}, \"op\": \"EQUAL\", \"value\": {\"stringValue\": \"" + token + "\"}}}} }";
        authenticatedPost(url, query, callback);
    }

    public void registerCheckIn(String documentId, String json, AuthRetryCallback callback) {
        String collectionName = isDemoMode ? "patio_diarias_demo" : "patio_diarias";
        String url = FIREBASE_URL + collectionName + "?documentId=" + documentId;
        authenticatedPost(url, json, callback);
    }

    public void patchDocument(String collection, String documentId, String json, AuthRetryCallback callback) {
        String collSuffix = isDemoMode ? "_demo" : "";
        String url = FIREBASE_URL + collection + collSuffix + "/" + documentId + 
            "?updateMask.fieldPaths=saidaTimestamp&updateMask.fieldPaths=status&updateMask.fieldPaths=isPago&updateMask.fieldPaths=formaPagamento&updateMask.fieldPaths=valorCobrado&updateMask.fieldPaths=updatedAt&updateMask.fieldPaths=timestamp";
        authenticatedPatch(url, json, callback);
    }

    public void findOpenStay(String mensalistaId, AuthRetryCallback callback) {
        String collSuffix = isDemoMode ? "_demo" : "";
        String url = FIREBASE_URL + ":runQuery";
        String query = "{\"structuredQuery\": {\"from\": [{\"collectionId\": \"patio_diarias" + collSuffix + "\"}], \"where\": {\"compositeFilter\": {\"op\": \"AND\", \"filters\": [ {\"fieldFilter\": {\"field\": {\"fieldPath\": \"mensalIstaIdRef\"}, \"op\": \"EQUAL\", \"value\": {\"stringValue\": \"" + mensalistaId + "\"}}}, {\"fieldFilter\": {\"field\": {\"fieldPath\": \"status\"}, \"op\": \"EQUAL\", \"value\": {\"integerValue\": 0}}} ]}}} }";
        authenticatedPost(url, query, callback);
    }

    public void getOccupiedHooks(AuthRetryCallback callback) {
        String collSuffix = isDemoMode ? "_demo" : "";
        String url = FIREBASE_URL + ":runQuery";
        String query = "{\"structuredQuery\": {\"from\": [{\"collectionId\": \"patio_diarias" + collSuffix + "\"}], \"where\": {\"fieldFilter\": {\"field\": {\"fieldPath\": \"status\"}, \"op\": \"EQUAL\", \"value\": {\"integerValue\": 0}}}} }";
        authenticatedPost(url, query, callback);
    }

    public void getTabelaAtual(AuthRetryCallback callback) {
        String url = FIREBASE_URL + "configuracoes/tabela_atual";
        authenticatedGet(url, callback);
    }

    public void getLatestPayment(String mensalistaId, AuthRetryCallback callback) {
        String collSuffix = isDemoMode ? "_demo" : "";
        String url = FIREBASE_URL + ":runQuery";
        String query = "{\"structuredQuery\": {\"from\": [{\"collectionId\": \"pagamentos\", \"allDescendants\": false}], \"where\": {\"compositeFilter\": {\"op\": \"AND\", \"filters\": []}}, \"orderBy\": [{\"field\": {\"fieldPath\": \"timestamp\"}, \"direction\": \"DESCENDING\"}], \"limit\": 5}, \"parent\": \"projects/ParaFatec-smartparking/databases/(default)/documents/mensalistas" + collSuffix + "/" + mensalistaId + "\"}";
        authenticatedPost(url, query, callback);
    }

    public void getDiaristaById(String id, AuthRetryCallback callback) {
        String collSuffix = isDemoMode ? "_demo" : "";
        String url = FIREBASE_URL + "patio_diarias" + collSuffix + "/" + id;
        authenticatedGet(url, callback);
    }

    public String generateQrToken() {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        StringBuilder sb = new StringBuilder();
        java.util.Random rnd = new java.util.Random();
        for (int i = 0; i < 6; i++) sb.append(chars.charAt(rnd.nextInt(chars.length())));
        return sb.toString();
    }

    public void registerPending(final String token, final String placa, final int tipo, final AuthRetryCallback callback) {
        String json = "{\"fields\": {" +
            "\"placa\": {\"stringValue\": \"" + placa + "\"}, " +
            "\"veiculoTipo\": {\"integerValue\": \"" + String.valueOf(tipo) + "\"}, " +
            "\"criadoEm\": {\"integerValue\": \"" + String.valueOf(System.currentTimeMillis()) + "\"}, " +
            "\"concluido\": {\"booleanValue\": false}" +
        "}}";
        String collectionName = isDemoMode ? "pendentes_registro_demo" : "pendentes_registro";
        String url = FIREBASE_URL + collectionName + "?documentId=" + token;
        authenticatedPost(url, json, callback);
    }

    public void checkPlateStatus(final String placa, final AuthRetryCallback callback) {
        String collMensalistas = isDemoMode ? "mensalistas_demo" : "mensalistas";
        String url = FIREBASE_URL + ":runQuery";
        String qJson = "{\"structuredQuery\": {\"from\": [{\"collectionId\": \"" + collMensalistas + "\"}], \"where\": {\"fieldFilter\": {\"field\": {\"fieldPath\": \"veiculoPlaca\"}, \"op\": \"EQUAL\", \"value\": {\"stringValue\": \"" + placa.toUpperCase() + "\"} }}, \"limit\": 1 }}";
        authenticatedPost(url, qJson, callback);
    }

    public void getActiveReservasGanchos(AuthRetryCallback callback) {
        String collSuffix = isDemoMode ? "_demo" : "";
        String url = FIREBASE_URL + ":runQuery";
        long now = System.currentTimeMillis();
        // Busca reservas que ainda não expiraram
        String query = "{\"structuredQuery\": {\"from\": [{\"collectionId\": \"reservas_ganchos" + collSuffix + "\"}], \"where\": {\"fieldFilter\": {\"field\": {\"fieldPath\": \"expiresAt\"}, \"op\": \"GREATER_THAN\", \"value\": {\"integerValue\": " + now + "}}}} }";
        authenticatedPost(url, query, callback);
    }

    public void registrarReservaGancho(int ganchoId, AuthRetryCallback callback) {
        String collSuffix = isDemoMode ? "_demo" : "";
        String docId = "reserva_" + ganchoId;
        long expiresAt = System.currentTimeMillis() + (3 * 60 * 1000); // 3 minutos de reserva
        String json = "{\"fields\": {\"ganchoId\": {\"integerValue\": " + ganchoId + "}, \"expiresAt\": {\"integerValue\": " + expiresAt + "}}}";
        String url = FIREBASE_URL + "reservas_ganchos" + collSuffix + "/" + docId;
        authenticatedPatch(url, json, callback);
    }

    public void limparReserva(int ganchoId, AuthRetryCallback callback) {
        String collSuffix = isDemoMode ? "_demo" : "";
        String url = FIREBASE_URL + "reservas_ganchos" + collSuffix + "/reserva_" + ganchoId;
        // No Firestore REST API, um DELETE remove o documento
        Request request = new Request.Builder().url(url).delete().build();
        client.newCall(request).enqueue(new Callback() {
            @Override public void onFailure(Call call, IOException e) { callback.onFailure(0, e.getMessage()); }
            @Override public void onResponse(Call call, Response response) throws IOException { callback.onSuccess(response.body().string()); }
        });
    }
}
