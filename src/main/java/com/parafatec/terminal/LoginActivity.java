package com.parafatec.terminal;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import com.parafatec.terminal.network.FirebaseRestClient;
import com.parafatec.terminal.util.VoiceManager;
import java.io.IOException;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Response;

public class LoginActivity extends Activity {

    private EditText etEmail, etPassword;
    private TextView tvLoginStatus;
    private Button btnLogin;
    private FirebaseRestClient firebase;
    private VoiceManager voice;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setContentView(R.layout.activity_login);

        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        tvLoginStatus = findViewById(R.id.tvLoginStatus);
        btnLogin = findViewById(R.id.btnLogin);

        voice = VoiceManager.getInstance(this);
        voice.beepSuccess(); // TESTE DE SOM INICIAL
        firebase = FirebaseRestClient.getInstance(this);

        // HIDE SYSTEM BAR (NAVIGATION) - Android 4.0.4
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION // hide nav bar
                | View.SYSTEM_UI_FLAG_FULLSCREEN // hide status bar
                | 0x00001000); // SYSTEM_UI_FLAG_IMMERSIVE_STICKY (API 19, ignora no 15)

        firebase = FirebaseRestClient.getInstance(this);

        // Se já tiver refreshToken longo válido na memória, tenta pular (comportamento de não expirar)
        SharedPreferences prefs = getSharedPreferences("TerminalPrefs", Context.MODE_PRIVATE);
        if (prefs.getBoolean("isLoggedIn", false)) {
             abrirMain();
        }

        btnLogin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                fazerLogin();
            }
        });

        new android.os.Handler().postDelayed(new Runnable() {
            @Override public void run() { 
                voice.speak("Olá! Sou seu assistente de autoatendimento. Por favor, faça seu login para iniciarmos."); 
            }
        }, 1500);
    }

    private void fazerLogin() {
        String email = etEmail.getText().toString().trim();
        String pwd = etPassword.getText().toString();
        
        // Regra de Negócio: Emails específicos ativam o Modo Demo
        boolean isDemo = email.equalsIgnoreCase("a@a.com") || email.equalsIgnoreCase("demo-google@example.com");

        if (email.isEmpty() || pwd.isEmpty()) {
            tvLoginStatus.setText("Preencha email e senha.");
            return;
        }

        tvLoginStatus.setText("Autenticando...");
        tvLoginStatus.setTextColor(0xFFFFFFFF);
        btnLogin.setEnabled(false);

        firebase.setDemoMode(isDemo);
        firebase.signIn(email, pwd, new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        tvLoginStatus.setText("Falha na rede.");
                        tvLoginStatus.setTextColor(0xFFF44336);
                        btnLogin.setEnabled(true);
                        voice.speak("Ocorreu uma falha de rede. Verifique a conexão.");
                    }
                });
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (response.isSuccessful()) {
                    String json = response.body().string();
                    firebase.parseAndSaveTokens(json);
                    SharedPreferences prefs = getSharedPreferences("TerminalPrefs", Context.MODE_PRIVATE);
                    prefs.edit().putBoolean("isLoggedIn", true).apply();
                    
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            abrirMain();
                        }
                    });
                } else {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            tvLoginStatus.setText("Login Inválido.");
                            tvLoginStatus.setTextColor(0xFFF44336);
                            btnLogin.setEnabled(true);
                            voice.speak("Login ou senha inválidos.");
                        }
                    });
                }
                response.close();
            }
        });
    }
    
    private void abrirMain() {
        voice.speak("Login realizado. Entrando no sistema.");
        Intent intent = new Intent(this, MainActivity.class);
        startActivity(intent);
        finish();
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
    }
}
