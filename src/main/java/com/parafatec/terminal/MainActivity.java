package com.parafatec.terminal;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.Camera;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.ViewGroup;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.common.BitMatrix;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.UUID;
import com.parafatec.terminal.camera.CameraPreview;
import com.parafatec.terminal.camera.QRCodeScanner;
import com.parafatec.terminal.network.FirebaseRestClient;
import com.parafatec.terminal.util.VoiceManager;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import android.net.Uri;
import android.widget.ProgressBar;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Response;
import okhttp3.Request;
import android.os.Build;
import android.Manifest;
import android.content.pm.PackageManager;
import androidx.core.content.FileProvider;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

@SuppressWarnings("deprecation")
public class MainActivity extends Activity implements QRCodeScanner.OnQRCodeScannedListener, VoiceManager.VoiceCallback {

    private Camera mCamera;
    private CameraPreview mPreview;
    private QRCodeScanner scanner;
    private VoiceManager voice;
    private FirebaseRestClient firebase;
    
    private FrameLayout qrOverlay;
    private LinearLayout dialogFormPlaca;
    private LinearLayout dialogQrFinal;
    private LinearLayout dialogVeiculos;
    private LinearLayout dialogCapacetes;
    private LinearLayout containerBotoesVeiculos, dialogCheckoutMoto, dialogPlanoVencido, dialogGenericSuccess, dialogAvisoGeral, dialogSeletorGanchos;
    
    private android.widget.GridLayout gridGanchos;
    private Button btnConfirmarSelecaoGanchos, btnCancelarSelecaoGanchos;
    private int maxHooksToSelect = 0;
    private List<Integer> selectedVisualHooks = new ArrayList<>();
    
    private ImageView ivQrCode, ivUpdateNotice;
    private EditText etPlacaTexto;
    private TextView tvStatus, tvInstrucao, tvContagemRegressiva, tvGanchosSugeridos, tvGanchosCheckout, tvMotoCheckoutInfo, tvInterativoStatus, tvGenericTitle, tvGenericInfo, tvAvisoGeralTitle, tvAvisoGeralSub, tvAvisoGeralDica, tvUpdateDetails, tvInstrucaoSeletorGanchos;
    private LinearLayout dialogUpdateFlow;
    private ProgressBar pbUpdateProgress;
    private String updateApkUrl = "";
    private boolean isUpdateDownloading = false;
    
    private Handler mainHandler = new Handler();
    private int currentCameraId = 1;
    
    private Runnable qrCountdownRunnable;
    private int qrTimeLeft = 30;
    
    private Runnable formCountdownRunnable;
    private int formTimeLeft = 15;
    private int activeSessionId = 0;
    
    // Protetor de Tela
    private FrameLayout screensaverOverlay;
    private TextView tvScreensaverInstrucao;
    private Runnable hibernateRunnable;
    private boolean isHibernated = false;
    
    // Novas Views v5.5
    private View scannerBorder;
    private View premiumProgressBar;
    private ValueAnimator progressAnimator;
    private int cameraRetryCount = 0;

    // Estado para sequenciamento de voz
    private Object pendingData = null;

    // Dados temporários do fluxo
    private String tempMensalistaId;
    private String tempNomeMensalista;
    private String tempPrimeiroNome;
    private String tempPlaca;
    private JSONArray tempVeiculos;
    private JSONObject tempActiveStay;
    private List<Integer> tempGanchos = new java.util.ArrayList<>();

    // Reserva local de ganchos (evita oferecer o mesmo gancho em check-ins simultâneos)
    private final java.util.Set<Integer> ganchosReservados = new java.util.HashSet<>();

    private boolean isDiaristaFlow = false;
    private double valorDiaristaCarro = 0.0;
    private double valorDiaristaMoto = 0.0;
    private double valorDiaristaBicicleta = 0.0;
    private String chavePixTerminal = "";
    
    public static boolean cobrarMensalistaForaDoDia = false;
    public static double diariaExtraMensalistaCarro = 0.0;
    public static double diariaExtraMensalistaMoto = 0.0;
    public static double diariaExtraMensalistaBicicleta = 0.0;
    
    // Novas Views Diarista
    private LinearLayout dialogTipoCadastro;
    private LinearLayout dialogDiaristaPix;
    private TextView tvDiaristaValor;
    private ImageView ivPixQrCode;
    private TextView tvPixInstruction;
    private LinearLayout llDiaristaBotoesPagamento;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setContentView(R.layout.activity_main);
        
        voice = VoiceManager.getInstance(this);
        voice.setCallback(this);
        firebase = FirebaseRestClient.getInstance(this);
        scanner = new QRCodeScanner(this);

        initViews();
        
        checkPermissions();
        
        SharedPreferences prefs = getSharedPreferences("TerminalPrefs", MODE_PRIVATE);
        currentCameraId = prefs.getInt("lastCameraId", 1); 
        
        initListeners();
    }

    private void initViews() {
        tvStatus = findViewById(R.id.tvStatus);
        tvInstrucao = findViewById(R.id.tvInstrucao);
        tvContagemRegressiva = findViewById(R.id.tvContagemRegressiva);
        tvGanchosSugeridos = findViewById(R.id.tvGanchosSugeridos);
        qrOverlay = findViewById(R.id.qrOverlay);
        dialogFormPlaca = findViewById(R.id.dialogFormPlaca);
        dialogQrFinal = findViewById(R.id.dialogQrFinal);
        dialogVeiculos = findViewById(R.id.dialogVeiculos);
        dialogCapacetes = findViewById(R.id.dialogCapacetes);
        dialogCheckoutMoto = findViewById(R.id.dialogCheckoutMoto);
        dialogPlanoVencido = findViewById(R.id.dialogPlanoVencido);
        dialogGenericSuccess = findViewById(R.id.dialogGenericSuccess);
        dialogAvisoGeral = findViewById(R.id.dialogAvisoGeral);
        dialogTipoCadastro = findViewById(R.id.dialogTipoCadastro);
        dialogDiaristaPix = findViewById(R.id.dialogDiaristaPix);
        dialogSeletorGanchos = findViewById(R.id.dialogSeletorGanchos);
        tvInstrucaoSeletorGanchos = findViewById(R.id.tvInstrucaoSeletorGanchos);
        gridGanchos = findViewById(R.id.gridGanchos);
        btnConfirmarSelecaoGanchos = findViewById(R.id.btnConfirmarSelecaoGanchos);
        btnCancelarSelecaoGanchos = findViewById(R.id.btnCancelarSelecaoGanchos);
        containerBotoesVeiculos = findViewById(R.id.containerBotoesVeiculos);
        ivQrCode = findViewById(R.id.ivQrCode);
        etPlacaTexto = findViewById(R.id.etPlacaTexto);
        tvGanchosCheckout = findViewById(R.id.tvGanchosCheckout);
        tvInterativoStatus = findViewById(R.id.tvInterativoStatus);
        tvGenericTitle = findViewById(R.id.tvGenericTitle);
        tvGenericInfo = findViewById(R.id.tvGenericInfo);
        tvAvisoGeralTitle = findViewById(R.id.tvAvisoGeralTitle);
        tvAvisoGeralSub = findViewById(R.id.tvAvisoGeralSub);
        tvAvisoGeralDica = findViewById(R.id.tvAvisoGeralDica);
        screensaverOverlay = findViewById(R.id.screensaverOverlay);
        tvScreensaverInstrucao = findViewById(R.id.tvScreensaverInstrucao);
        scannerBorder = findViewById(R.id.scannerBorder);
        premiumProgressBar = findViewById(R.id.premiumProgressBar);
        tvMotoCheckoutInfo = findViewById(R.id.tvMotoCheckoutInfo);
        ivUpdateNotice = findViewById(R.id.ivUpdateNotice);
        dialogUpdateFlow = findViewById(R.id.dialogUpdateFlow);
        tvUpdateDetails = findViewById(R.id.tvUpdateDetails);
        pbUpdateProgress = findViewById(R.id.pbUpdateProgress);
        mPreview = findViewById(R.id.cameraPreview);
        
        tvDiaristaValor = findViewById(R.id.tvDiaristaValor);
        ivPixQrCode = findViewById(R.id.ivPixQrCode);
        tvPixInstruction = findViewById(R.id.tvPixInstruction);
        llDiaristaBotoesPagamento = findViewById(R.id.llDiaristaBotoesPagamento);

        fetchPrecosConfig();
        cleanupOldUpdates();
        checkForUpdates(false);
    }

    private void initListeners() {
        resetInactivityTimer();

        screensaverOverlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { wakeUp(); }
        });

        ivUpdateNotice.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (isUpdateDownloading) return;
                Toast.makeText(MainActivity.this, "Buscando atualizações...", Toast.LENGTH_SHORT).show();
                checkForUpdates(true);
                resetInactivityTimer();
            }
        });

        findViewById(R.id.btnUpdateCancel).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dialogUpdateFlow.setVisibility(View.GONE);
                resetInactivityTimer();
            }
        });

        findViewById(R.id.btnUpdateConfirm).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (updateApkUrl.isEmpty()) return;
                startUpdateProcess(updateApkUrl);
            }
        });

        findViewById(R.id.btnNovoCliente).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { 
                resetStates();
                scanner.setScanning(false);
                animarAparecimento(qrOverlay);
                animarAparecimento(dialogTipoCadastro);
                voice.speak(getGreeting() + ". Você é mensalista ou diarista?");
            }
        });

        findViewById(R.id.btnEscolherMensalista).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                isDiaristaFlow = false;
                dialogTipoCadastro.setVisibility(View.GONE);
                abrirFormularioPlaca();
            }
        });

        findViewById(R.id.btnEscolherDiarista).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                isDiaristaFlow = true;
                dialogTipoCadastro.setVisibility(View.GONE);
                abrirFormularioPlaca();
            }
        });

        findViewById(R.id.btnToggleCâmera).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                currentCameraId = (currentCameraId == 1) ? 0 : 1;
                getSharedPreferences("TerminalPrefs", MODE_PRIVATE).edit().putInt("lastCameraId", currentCameraId).apply();
                recreate();
            }
        });

        findViewById(R.id.btnGerarQrCodeServer).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String placa = etPlacaTexto.getText().toString().trim().toUpperCase();
                if (placa.length() < 7 && (pendingData == null || (Integer)pendingData != 3)) { showError("Digite uma placa válida."); return; }
                if (!isDiaristaFlow) {
                    gerarNovoCadastro(placa);
                } else {
                    int tipo = (pendingData != null && pendingData instanceof Integer) ? (Integer) pendingData : 2;
                    if (tipo == 1) { // Moto
                        tempPlaca = placa;
                        tempGanchos.clear(); // Limpa seleções anteriores
                        dialogFormPlaca.setVisibility(View.GONE);
                        voice.speak("Deseja guardar capacetes?");
                        animarAparecimento(qrOverlay);
                        animarAparecimento(dialogCapacetes);
                    } else {
                        irParaPagamentoDiarista(placa, tipo);
                    }
                }
            }
        });

        // Garantir botão VOLTAR funcional no PIX
        View btnVoltarPix = findViewById(R.id.btnVoltarPix);
        if (btnVoltarPix != null) {
            btnVoltarPix.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dialogDiaristaPix.setVisibility(View.GONE);
                    animarAparecimento(dialogFormPlaca);
                }
            });
        }

        findViewById(R.id.btnPagarBalcao).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                gerarDiarista(placaSalvaTemporaria(), false, null, tempGanchos);
            }
        });

        findViewById(R.id.btnGerarPix).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int tipo = (pendingData != null && pendingData instanceof Integer) ? (Integer) pendingData : 2;
                double valor = tipo == 1 ? valorDiaristaMoto : (tipo == 3 ? valorDiaristaBicicleta : valorDiaristaCarro);
                android.graphics.Bitmap qr = gerarPixEMVCo(valor, chavePixTerminal);
                if (qr != null) {
                    ivPixQrCode.setImageBitmap(qr);
                    ivPixQrCode.setVisibility(View.VISIBLE);
                    llDiaristaBotoesPagamento.setVisibility(View.GONE);
                    findViewById(R.id.btnConfirmarPixPago).setVisibility(View.VISIBLE);
                    tvPixInstruction.setText("Escaneie o QR Code no seu banco.");
                    voice.speak("Escaneie o QR code no aplicativo do seu banco. Após pagar, libere na tela.");
                } else {
                    showError("Erro ao gerar PIX.");
                }
            }
        });

        findViewById(R.id.btnConfirmarPixPago).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                gerarDiarista(placaSalvaTemporaria(), true, 2, tempGanchos); // 2 = PIX
            }
        });

        findViewById(R.id.btnFecharQr).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { resetStates(); scanner.setScanning(true); }
        });

        findViewById(R.id.btnMaisTempo).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { 
                qrTimeLeft += 30; 
                tvContagemRegressiva.setText(String.format("O código expira em %d segundos...", qrTimeLeft));
            }
        });

        findViewById(R.id.btnCancelarForm).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { resetStates(); scanner.setScanning(true); }
        });

        findViewById(R.id.btnEntendiVencido).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { resetStates(); scanner.setScanning(true); }
        });

        findViewById(R.id.btnTipoBicicleta).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                pendingData = 3; // Selecionando bicicleta no form
                v.setBackgroundColor(Color.parseColor("#4CAF50"));
                findViewById(R.id.btnTipoMoto).setBackgroundColor(Color.parseColor("#444444"));
                findViewById(R.id.btnTipoCarro).setBackgroundColor(Color.parseColor("#444444"));
            }
        });

        findViewById(R.id.btnTipoCarro).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                pendingData = 2; // Selecionando carro no form
                v.setBackgroundColor(Color.parseColor("#4CAF50"));
                findViewById(R.id.btnTipoMoto).setBackgroundColor(Color.parseColor("#444444"));
                findViewById(R.id.btnTipoBicicleta).setBackgroundColor(Color.parseColor("#444444"));
            }
        });

        findViewById(R.id.btnTipoMoto).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                pendingData = 1; // Selecionando moto no form
                v.setBackgroundColor(Color.parseColor("#2196F3"));
                findViewById(R.id.btnTipoCarro).setBackgroundColor(Color.parseColor("#444444"));
                findViewById(R.id.btnTipoBicicleta).setBackgroundColor(Color.parseColor("#444444"));
            }
        });

        findViewById(R.id.btnCaps0).setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { confirmarEntradaComCapacetes(1, 0, new ArrayList<Integer>(), activeSessionId); } });
        findViewById(R.id.btnCaps1).setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { abrirSeletorDeGanchos(1, activeSessionId); } });
        findViewById(R.id.btnCaps2).setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { abrirSeletorDeGanchos(2, activeSessionId); } });
        
        btnCancelarSelecaoGanchos.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dialogSeletorGanchos.setVisibility(View.GONE);
                dialogCapacetes.setVisibility(View.VISIBLE);
                selectedVisualHooks.clear();
                btnConfirmarSelecaoGanchos.setVisibility(View.INVISIBLE);
            }
        });
        
        btnConfirmarSelecaoGanchos.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (selectedVisualHooks.size() == maxHooksToSelect) {
                    dialogSeletorGanchos.setVisibility(View.GONE);
                    // O método confirmarEntradaComCapacetes se encarregará de prosseguir
                    confirmarEntradaComCapacetes(1, maxHooksToSelect, new ArrayList<Integer>(selectedVisualHooks), activeSessionId);
                }
            }
        });
        
        findViewById(R.id.btnConfirmarCheckinMoto).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (pendingData instanceof List) {
                    List<Integer> sugeridos = (List<Integer>) pendingData;
                    confirmarEntradaComCapacetes(1, sugeridos.size(), sugeridos, activeSessionId);
                }
            }
        });
        
        findViewById(R.id.btnCancelarVeiculo).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { resetStates(); scanner.setScanning(true); }
        });
    }

    // --- INTERFACE DE VOZ ---
    @Override
    public void onSpeechDone(final String utteranceId) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if ("ACTION_RESET_SCAN".equals(utteranceId) || "ACTION_INVALID".equals(utteranceId) || "ACTION_REDIRECT_BALCAO".equals(utteranceId) || "ACTION_PLAN_EXPIRED".equals(utteranceId) || "ACTION_CHECKOUT_SUCCESS".equals(utteranceId)) {
                    resetStates(); scanner.setScanning(true);
                } else if ("ACTION_LOGIN_REDIRECT".equals(utteranceId)) {
                    logout();
                } else if ("ACTION_CHECKOUT_MOTO".equals(utteranceId)) {
                    // O checkout agora mostra a modal dedicada gerenciada no postDelayed
                }
            }
        });
    }

    // --- FLUXO PRINCIPAL ---
    @Override
    public void onQRCodeScanned(final String text) {
        if (isHibernated) { runOnUiThread(new Runnable() { @Override public void run() { wakeUp(); } }); }
        resetInactivityTimer();
        if (!scanner.isScanning()) return; 
        
        // Visual 1: Scanner Glow
        runOnUiThread(new Runnable() { @Override public void run() { animarScannerGlow(); } });
        
        scanner.setScanning(false);
        final String rawToken = (text != null) ? text.trim() : "";
        performIdentification(rawToken);
    }

    private void performIdentification(final String rawToken) {
        resetStates(); // Incrementa activeSessionId e limpa UI
        final int sessionId = activeSessionId;
        Log.d("MainActivity", "Identifying token: " + rawToken + " (SID:" + sessionId + ")");
        
        voice.beepSuccess();
        voice.speak("Identificando...", "ACTION_CONSULTING", true);
        tvStatus.setText("Identificando...");
        tvInstrucao.setText("Acessando seu cadastro...");
        animarAparecimento(qrOverlay);
        animarAparecimento(tvInterativoStatus);
        animarProgresso(true);
        tvInterativoStatus.setText("Buscando no sistema...");

        firebase.findMensalistaByToken(rawToken, new FirebaseRestClient.AuthRetryCallback() {
            @Override
            public void onSuccess(String body) {
                if (activeSessionId != sessionId) return;
                if (body.contains("\"document\"")) {
                    processarMensalista(body, sessionId);
                } else {
                    buscarDiarista(rawToken, sessionId);
                }
            }

            @Override
            public void onFailure(int code, String error) {
                if (activeSessionId != sessionId) return;
                tratarErroTransparente(code, error);
            }
        });
    }

    private void buscarDiarista(final String rawToken, final int sessionId) {
        firebase.getDiaristaById(rawToken, new FirebaseRestClient.AuthRetryCallback() {
            @Override
            public void onSuccess(String body) {
                if (activeSessionId != sessionId) return;
                try {
                    org.json.JSONObject obj = new org.json.JSONObject(body);
                    org.json.JSONObject fields = obj.getJSONObject("fields");
                    
                    int status = getJSONInt(fields, "status", 0);
                    boolean isPago = false;
                    try {
                        isPago = fields.getJSONObject("isPago").getBoolean("booleanValue");
                    } catch (Exception e) {}
                    
                    final String placa = getJSONString(fields, "placa", "Veículo");
                    
                    if (status == 1) {
                        runOnUiThread(new Runnable() { @Override public void run() {
                            tvAvisoGeralTitle.setText("AVISO ⚠️");
                            tvAvisoGeralSub.setText("Saída já registrada.");
                            tvAvisoGeralDica.setText("Este comprovante já foi utilizado.");
                            animarAparecimento(qrOverlay);
                            animarAparecimento(dialogAvisoGeral);
                            voice.speak("A saída desse comprovante já foi registrada.", "ACTION_INVALID", false);
                            mainHandler.postDelayed(new Runnable() { @Override public void run() { resetStates(); scanner.setScanning(true); } }, 4000);
                        }});
                        return;
                    }

                    if (isPago) {
                        // Faz o checkout no firebase mudando status para 1 e saidaTimestamp
                        long now = System.currentTimeMillis();
                        String docId = obj.getString("name").substring(obj.getString("name").lastIndexOf("/") + 1);
                        String patchJson = "{\"fields\": {\"saidaTimestamp\": {\"integerValue\": \"" + now + "\"}, \"status\": {\"integerValue\": \"1\"}}}";
                        
                        String suffix = "";
                        android.content.SharedPreferences prefs = getSharedPreferences("TerminalPrefs", MODE_PRIVATE);
                        if (prefs.getBoolean("isDemoMode", false)) suffix = "_demo";
                        
                        firebase.authenticatedPatch("https://firestore.googleapis.com/v1/projects/ParaFatec-smartparking/databases/(default)/documents/patio_diarias" + suffix + "/" + docId, patchJson, new FirebaseRestClient.AuthRetryCallback() {
                            @Override public void onSuccess(String res) {
                                runOnUiThread(new Runnable() { @Override public void run() {
                                    tvGenericTitle.setText("SAÍDA CONFIRMADA! ✅");
                                    tvGenericInfo.setText("Valeu!\nPlaca " + placa + " liberada.");
                                    animarAparecimento(qrOverlay);
                                    animarAparecimento(dialogGenericSuccess);
                                    tvStatus.setText("SAÍDA REALIZADA");
                                }});
                                voice.speak("Sucesso! Pode avançar. Volte sempre.", "ACTION_CHECKOUT_SUCCESS", false);
                                mainHandler.postDelayed(new Runnable() { @Override public void run() { resetStates(); scanner.setScanning(true); } }, 4000);
                            }
                            @Override public void onFailure(int code, String error) {
                                tratarErroTransparente(code, error);
                            }
                        });

                    } else {
                        runOnUiThread(new Runnable() { @Override public void run() {
                            tvAvisoGeralTitle.setText("PAGAMENTO PENDENTE ⚠️");
                            tvAvisoGeralSub.setText("Dirija-se ao Caixa");
                            tvAvisoGeralDica.setText("Por favor, acerte o pagamento no balcão\nantes de sair. Placa: " + placa);
                            animarAparecimento(qrOverlay);
                            animarAparecimento(dialogAvisoGeral);
                            voice.speak("Pagamento pendente. Por favor, acerte o valor no balcão antes de sair.", "ACTION_REDIRECT_BALCAO", false);
                            mainHandler.postDelayed(new Runnable() { @Override public void run() { resetStates(); scanner.setScanning(true); } }, 6000);
                        }});
                    }
                } catch (Exception e) {
                    tratarErroTransparente(500, "Erro ao ler dados do diarista");
                }
            }
            @Override
            public void onFailure(int code, String error) {
                if (activeSessionId != sessionId) return;
                if (code == 404 || bodyContainsEmpty(error)) {
                    runOnUiThread(new Runnable() { @Override public void run() {
                        tvAvisoGeralTitle.setText("CÓDIGO INVÁLIDO ❌");
                        tvAvisoGeralSub.setText("QR Code não identificado.");
                        tvAvisoGeralDica.setText("Tente de novo ou toque em\nNOVO CLIENTE na tela.");
                        animarAparecimento(qrOverlay);
                        animarAparecimento(dialogAvisoGeral);
                        voice.speak("Falha! Código inválido.", "ACTION_INVALID", false);
                        mainHandler.postDelayed(new Runnable() { @Override public void run() { resetStates(); scanner.setScanning(true); } }, 4000);
                    }});
                } else {
                    tratarErroTransparente(code, error);
                }
            }
        });
    }

    private void tratarErroTransparente(final int code, final String error) {
        Log.e("MainActivity", "Firebase error " + code + ": " + error);
        runOnUiThread(new Runnable() { @Override public void run() {
            animarAparecimento(qrOverlay);
            animarAparecimento(dialogAvisoGeral);
            
            if (code == 401) {
                tvAvisoGeralTitle.setText("SESSÃO EXPIROU 🔑");
                tvAvisoGeralSub.setText("Preciso de novo login.");
                tvAvisoGeralDica.setText("Por favor, peça ajuda para\nrealizar o login novamente.");
                voice.speak("Minha sessão expirou e não consegui renovar automaticamente. Por favor, faça o login novamente para me ajudar.", "ACTION_LOGIN_REDIRECT", false);
            } else if (code == -1) {
                tvAvisoGeralTitle.setText("SEM CONEXÃO 🌐");
                tvAvisoGeralSub.setText("Estou sem sinal de internet.");
                tvAvisoGeralDica.setText("Tente de novo em instantes ou\nverifique o roteador.");
                voice.speak("Estou sem conexão no momento. Por favor, tente novamente. Se continuar assim, vá até o atendimento ali no balcão que eles te ajudam.", "ACTION_RESET_SCAN", false);
            } else {
                tvAvisoGeralTitle.setText("ERRO TÉCNICO ⚙️");
                tvAvisoGeralSub.setText("Falha na comunicação.");
                tvAvisoGeralDica.setText("Ocorreu um erro (Cod:" + code + ").\nFale com o suporte no balcão.");
                voice.speak("Falha técnica no sistema.", "ACTION_RESET_SCAN", false);
            }
            mainHandler.postDelayed(new Runnable() { @Override public void run() { resetStates(); scanner.setScanning(true); } }, 5000);
        }});
    }

    private boolean bodyContainsEmpty(String body) { return body != null && (body.equals("[]") || body.contains("\"error\"")); }

    private void processarMensalista(String body, final int sessionId) {
        try {
            JSONArray arr = new JSONArray(body);
            JSONObject doc = arr.getJSONObject(0).getJSONObject("document");
            final JSONObject fields = doc.getJSONObject("fields");
            tempMensalistaId = doc.getString("name").substring(doc.getString("name").lastIndexOf("/") + 1);
            tempNomeMensalista = fields.getJSONObject("nome").optString("stringValue", "Mensalista");
            tempPrimeiroNome = tempNomeMensalista.trim();
            
            // Extrair veículos DE ANTES da chamada assíncrona para evitar NullPointer
            tempVeiculos = new JSONArray();
            if (fields.has("veiculos")) {
                tempVeiculos = fields.getJSONObject("veiculos").getJSONObject("arrayValue").getJSONArray("values");
            } else if (fields.has("veiculoPlaca")) {
                JSONObject mock = new JSONObject("{\"mapValue\":{\"fields\":{\"placa\":{\"stringValue\":\""+fields.getJSONObject("veiculoPlaca").getString("stringValue")+"\"},\"tipo\":{\"integerValue\":\"2\"}}}}");
                tempVeiculos.put(mock);
            }

            final int statusPagamento = getJSONInt(fields, "statusPagamento", 0);

            // 2. Buscar Vencimento Preciso na Sub-coleção
            firebase.getLatestPayment(tempMensalistaId, new FirebaseRestClient.AuthRetryCallback() {
                @Override public void onSuccess(String payBody) {
                    if (activeSessionId != sessionId) return;
                    try {
                        String dataVencimento = "";
                        boolean encontrouPagamentoValido = false;
                        if (payBody.contains("\"document\"")) {
                            JSONArray pagamentos = new JSONArray(payBody);
                            for (int i = 0; i < pagamentos.length(); i++) {
                                JSONObject pDoc = pagamentos.getJSONObject(i).optJSONObject("document");
                                if (pDoc != null && pDoc.has("fields")) {
                                    JSONObject pFields = pDoc.getJSONObject("fields");
                                    
                                    boolean aprovado = true;
                                    if (pFields.has("status")) {
                                        String st = pFields.getJSONObject("status").optString("stringValue", "");
                                        if (st.equalsIgnoreCase("pendente") || st.equalsIgnoreCase("cancelled") || st.equalsIgnoreCase("rejected") || st.equalsIgnoreCase("0")) {
                                            aprovado = false;
                                        }
                                        if (pFields.getJSONObject("status").has("integerValue")) {
                                            int stInt = pFields.getJSONObject("status").optInt("integerValue", -1);
                                            if (stInt == 0 || stInt == 2) aprovado = false; // Assuming 1 is paid, 0 pending, 2 rejected
                                        }
                                    } else if (pFields.has("isPago")) {
                                        aprovado = pFields.getJSONObject("isPago").optBoolean("booleanValue", false);
                                    }
                                    
                                    if (aprovado) {
                                        String dV = getJSONString(pFields, "dataVencimento", "");
                                        if (!dV.isEmpty()) {
                                            dataVencimento = dV;
                                            encontrouPagamentoValido = true;
                                            break;
                                        }
                                    }
                                }
                            }
                        }
                        
                        if (dataVencimento.isEmpty() && !encontrouPagamentoValido) {
                            if (statusPagamento != 0) {
                                bloquearPorVencimento(); return;
                            }
                            dataVencimento = getJSONString(fields, "dataVencimento", "");
                            if (!dataVencimento.isEmpty()) {
                                if (isVencido(dataVencimento)) {
                                    bloquearPorVencimento(); return;
                                }
                            } else {
                                String ultimaData = getJSONString(fields, "ultimaDataPagamento", "");
                                if (!ultimaData.isEmpty() && isPlanoVencidoPelaUltimaData(ultimaData)) {
                                    bloquearPorVencimento(); return;
                                }
                            }
                        } else if (isVencido(dataVencimento)) {
                            bloquearPorVencimento(); return;
                        }

                        // Fluxo Normal (Check-out ou Check-in)
                        continuarProcessamentoMensalista(sessionId);

                    } catch (Exception e) {
                        Log.e("MainActivity", "Erro ao processar pagamento", e);
                        continuarProcessamentoMensalista(sessionId); // Tenta seguir se falhar o extra
                    }
                }
                @Override public void onFailure(int code, String error) {
                    if (activeSessionId != sessionId) return;
                    Log.w("MainActivity", "Falha ao buscar pagamento: " + error);
                    continuarProcessamentoMensalista(sessionId);
                }
            });
        } catch (Exception e) { Log.e("MainActivity", "Parse error", e); showError("Erro nos dados."); scanner.setScanning(true); }
    }

    private void bloquearPorVencimento() {
        voice.speak("Seu plano parece que já venceu, " + tempPrimeiroNome + ". Dá uma passadinha no atendimento, pra gente regularizar sua situação.", "ACTION_PLAN_EXPIRED", false);
        scanner.setScanning(true);
    }

    private void continuarProcessamentoMensalista(final int sessionId) {
        firebase.findOpenStay(tempMensalistaId, new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String stayBody) {
                if (activeSessionId != sessionId) return;
                if (stayBody.contains("\"document\"")) {
                    try {
                        tempActiveStay = new JSONArray(stayBody).getJSONObject(0).getJSONObject("document");
                        runOnUiThread(new Runnable() { @Override public void run() { 
                            try { realizarCheckOut(sessionId); } catch(Exception e) { showError("Erro no pátio."); scanner.setScanning(true); }
                        }});
                    } catch (Exception e) { showError("Erro no pátio."); scanner.setScanning(true); }
                } else {
                    runOnUiThread(new Runnable() { @Override public void run() { prepararCheckIn(sessionId); } });
                }
            }
            @Override public void onFailure(int code, String error) { 
                if (activeSessionId != sessionId) return;
                tratarErroTransparente(code, error); 
            }
        });
    }

    private boolean isVencido(String dateStr) {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy");
            Date vencDate = sdf.parse(dateStr);
            
            Calendar calVenc = Calendar.getInstance();
            calVenc.setTime(vencDate);
            calVenc.set(Calendar.HOUR_OF_DAY, 23);
            calVenc.set(Calendar.MINUTE, 59);
            calVenc.set(Calendar.SECOND, 59);
            calVenc.set(Calendar.MILLISECOND, 999);

            return new Date().after(calVenc.getTime());
        } catch (Exception e) { return false; }
    }

    private boolean isPlanoVencidoPelaUltimaData(String dateStr) {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy");
            Date pagDate = sdf.parse(dateStr);
            Calendar cal = Calendar.getInstance();
            cal.setTime(pagDate);
            cal.add(Calendar.MONTH, 1);
            return new Date().after(cal.getTime());
        } catch (Exception e) { return false; }
    }

    private int getJSONInt(JSONObject fields, String key, int fallback) {
        if (!fields.has(key)) return fallback;
        try {
            JSONObject field = fields.getJSONObject(key);
            if (field.has("integerValue")) return Integer.parseInt(field.getString("integerValue"));
            if (field.has("doubleValue")) return (int) field.getDouble("doubleValue");
            if (field.has("stringValue")) return Integer.parseInt(field.getString("stringValue"));
        } catch (Exception e) {}
        return fallback;
    }

    private String getJSONString(JSONObject fields, String key, String fallback) {
        if (!fields.has(key)) return fallback;
        try {
            return fields.getJSONObject(key).optString("stringValue", fallback);
        } catch (Exception e) {}
        return fallback;
    }

    private void prepararCheckIn(final int sessionId) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (activeSessionId != sessionId) return;
                if (tempVeiculos.length() > 1) {
                    voice.speak("Selecione a placa do veículo.", "ACTION_SHOW_PLATES", false);
                    animarAparecimento(qrOverlay);
                    animarAparecimento(dialogVeiculos);
                    containerBotoesVeiculos.removeAllViews();
                    for (int i=0; i<tempVeiculos.length(); i++) {
                        try {
                            final JSONObject vFields = tempVeiculos.getJSONObject(i).getJSONObject("mapValue").getJSONObject("fields");
                            final String placa = getJSONString(vFields, "placa", "");
                            final int tipo = getJSONInt(vFields, "tipo", 2);
                            Button btn = new Button(MainActivity.this);
                            btn.setText(placa + (tipo == 1 ? " (MOTO)" : (tipo == 3 ? " (BIKE)" : " (CARRO)")));
                            btn.setLayoutParams(new LinearLayout.LayoutParams(-1, 80));
                            btn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { iniciarCheckInComVeiculo(placa, tipo, sessionId); } });
                            containerBotoesVeiculos.addView(btn);
                        } catch (Exception e) { Log.e("MainActivity", "Erro item frota", e); }
                    }
                } else if (tempVeiculos.length() == 1) {
                    try {
                        JSONObject vFields = tempVeiculos.getJSONObject(0).getJSONObject("mapValue").getJSONObject("fields");
                        Log.d("MainActivity", "Veiculo JSON: " + vFields.toString());
                        String placa = getJSONString(vFields, "placa", "");
                        int tipo = getJSONInt(vFields, "tipo", 2);
                        if (placa.isEmpty()) throw new Exception("Placa vazia no JSON");
                        iniciarCheckInComVeiculo(placa, tipo, sessionId);
                    } catch (Exception e) { 
                        Log.e("MainActivity", "Erro ao processar veículo único", e);
                        showError("Falha no veículo."); 
                        scanner.setScanning(true); 
                    }
                } else {
                    showError("Cadastro sem placas."); scanner.setScanning(true);
                }
            }
        });
    }

    private void iniciarCheckInComVeiculo(final String placa, final int tipo, final int sessionId) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (activeSessionId != sessionId) return;
                tempPlaca = placa; // Salva a placa selecionada
                pendingData = placa; 
                dialogVeiculos.setVisibility(View.GONE);
                if (tipo == 1) {
                    tvInterativoStatus.setText("Preparando opções de capacete...");
                    tvInterativoStatus.setVisibility(View.GONE);
                    voice.speak("Deseja guardar capacetes?", "ACTION_SHOW_HELMETS", false);
                    animarAparecimento(qrOverlay);
                    animarAparecimento(dialogCapacetes);
                } else {
                    confirmarEntradaComCapacetes(tipo, 0, new ArrayList<Integer>(), sessionId);
                }
            }
        });
    }

    private void abrirSeletorDeGanchos(final int qtd, final int sessionId) {
        if (qtd <= 0) {
            tratarFluxoPagamentoOuRegistro(1, new ArrayList<Integer>(), sessionId);
            return;
        }

        firebase.getTabelaAtual(new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String configBody) {
                if (activeSessionId != sessionId) return;
                int totalVagas = 20;
                try { totalVagas = Integer.parseInt(new JSONObject(configBody).getJSONObject("fields").getJSONObject("vagasCapacete").getString("integerValue")); } catch(Exception e){}
                final int finalTotal = totalVagas;

                // 1. Busca ocupados no pátio
                firebase.getOccupiedHooks(new FirebaseRestClient.AuthRetryCallback() {
                    @Override public void onSuccess(String staysBody) {
                        if (activeSessionId != sessionId) return;
                        final List<Integer> ocupados = new ArrayList<Integer>();
                        try {
                            JSONArray arr = new JSONArray(staysBody);
                            for(int i=0; i<arr.length(); i++) {
                                if (!arr.getJSONObject(i).has("document")) continue;
                                JSONObject f = arr.getJSONObject(i).getJSONObject("document").getJSONObject("fields");
                                if (f.has("capacetes")) {
                                    JSONArray caps = f.getJSONObject("capacetes").getJSONObject("arrayValue").getJSONArray("values");
                                    for(int j=0; j<caps.length(); j++) ocupados.add(Integer.parseInt(caps.getJSONObject(j).getString("integerValue")));
                                } else if (f.has("capacete")) {
                                    ocupados.add(Integer.parseInt(f.getJSONObject("capacete").getString("integerValue")));
                                }
                            }
                        } catch(Exception e){}

                        // 2. Busca reservas temporárias de outros terminais
                        firebase.getActiveReservasGanchos(new FirebaseRestClient.AuthRetryCallback() {
                            @Override public void onSuccess(String resBody) {
                                if (activeSessionId != sessionId) return;
                                try {
                                    JSONArray arr = new JSONArray(resBody);
                                    for(int i=0; i<arr.length(); i++) {
                                        if (!arr.getJSONObject(i).has("document")) continue;
                                        JSONObject f = arr.getJSONObject(i).getJSONObject("document").getJSONObject("fields");
                                        if (f.has("ganchoId")) ocupados.add(Integer.parseInt(f.getJSONObject("ganchoId").getString("integerValue")));
                                    }
                                } catch(Exception e){}
                                renderizarGridGanchos(ocupados, finalTotal, qtd, sessionId);
                            }
                            @Override public void onFailure(int code, String error) { 
                                renderizarGridGanchos(ocupados, finalTotal, qtd, sessionId); // fallback ignorando reservas
                            }
                        });
                    }
                    @Override public void onFailure(int code, String error) { 
                        showError("Erro ao consultar ganchos.");
                    }
                });
            }
            @Override public void onFailure(int code, String error) { 
                showError("Erro ao carregar tabela.");
            }
        });
    }

    private void renderizarGridGanchos(final List<Integer> ocupados, final int total, final int qtd, final int sessionId) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (activeSessionId != sessionId) return;
                maxHooksToSelect = qtd;
                selectedVisualHooks.clear();
                
                dialogCapacetes.setVisibility(View.GONE);
                dialogSeletorGanchos.setVisibility(View.VISIBLE);
                btnConfirmarSelecaoGanchos.setVisibility(View.INVISIBLE);
                tvInstrucaoSeletorGanchos.setText("Selecione " + qtd + " gancho" + (qtd > 1 ? "s" : "") + " para seu" + (qtd > 1 ? "s" : "") + " capacete" + (qtd > 1 ? "s" : ""));
                
                gridGanchos.removeAllViews();
                
                for (int i = 1; i <= total; i++) {
                    final int hookNumber = i;
                    final Button btn = new Button(MainActivity.this);
                    btn.setText(String.valueOf(hookNumber));
                    btn.setTextSize(20);
                    btn.setTextColor(Color.WHITE);
                    
                    android.widget.GridLayout.LayoutParams params = new android.widget.GridLayout.LayoutParams();
                    params.width = 80;
                    params.height = 80;
                    params.setMargins(8, 8, 8, 8);
                    btn.setLayoutParams(params);
                    
                    if (ocupados.contains(hookNumber)) {
                        btn.setBackgroundColor(Color.parseColor("#D32F2F")); // Vermelho
                        btn.setEnabled(false);
                    } else {
                        btn.setBackgroundColor(Color.parseColor("#388E3C")); // Verde
                        btn.setEnabled(true);
                        btn.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                if (selectedVisualHooks.contains(hookNumber)) {
                                    selectedVisualHooks.remove(Integer.valueOf(hookNumber));
                                    btn.setBackgroundColor(Color.parseColor("#388E3C")); // Volta a ficar Verde
                                } else {
                                    if (selectedVisualHooks.size() < maxHooksToSelect) {
                                        selectedVisualHooks.add(hookNumber);
                                        btn.setBackgroundColor(Color.parseColor("#1976D2")); // Selecionado fica Azul
                                    } else {
                                        Toast.makeText(MainActivity.this, "Você já selecionou a quantidade solicitada.", Toast.LENGTH_SHORT).show();
                                    }
                                }
                                
                                if (selectedVisualHooks.size() == maxHooksToSelect) {
                                    btnConfirmarSelecaoGanchos.setVisibility(View.VISIBLE);
                                } else {
                                    btnConfirmarSelecaoGanchos.setVisibility(View.INVISIBLE);
                                }
                            }
                        });
                    }
                    gridGanchos.addView(btn);
                }
                
                voice.speak("Por favor, selecione " + qtd + " gancho" + (qtd > 1 ? "s" : "") + " na tela.", "generic", false);
            }
        });
    }

    private void confirmarEntradaComCapacetes(final int veiculoTipo, final int qtd, final List<Integer> ganchos, final int sessionId) {
        if (activeSessionId != sessionId) return;
        this.tempGanchos = ganchos;
        tratarFluxoPagamentoOuRegistro(veiculoTipo, ganchos, sessionId);
    }

    private void irParaPagamentoDiarista(String placa, int tipo) {
        tempPlaca = placa;
        double valor = tipo == 1 ? valorDiaristaMoto : (tipo == 3 ? valorDiaristaBicicleta : valorDiaristaCarro);
        dialogFormPlaca.setVisibility(View.GONE);
        dialogCapacetes.setVisibility(View.GONE);
        animarAparecimento(qrOverlay);
        animarAparecimento(dialogDiaristaPix);
        tvDiaristaValor.setText(String.format("Valor: R$ %.2f", valor));
        ivPixQrCode.setVisibility(View.GONE);
        llDiaristaBotoesPagamento.setVisibility(View.VISIBLE);
        findViewById(R.id.btnConfirmarPixPago).setVisibility(View.GONE);
        tvPixInstruction.setText("Deseja pagar agora via PIX ou no balcão?");
        voice.speak("O valor é " + valor + " reais. Escolha a forma de pagamento na tela.");
    }

    private void tratarFluxoPagamentoOuRegistro(final int veiculoTipo, final List<Integer> ganchos, final int sessionId) {
        if (isDiaristaFlow) {
            irParaPagamentoDiarista(tempPlaca, veiculoTipo);
            return;
        }

        // Fluxo de Mensalista
        final String placa = (tempPlaca != null) ? tempPlaca : ""; 
        runOnUiThread(new Runnable() { @Override public void run() { tvInterativoStatus.setText("Registrando entrada..."); tvInterativoStatus.setVisibility(View.VISIBLE); } });

        Calendar cal = Calendar.getInstance();
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        int entryPeriod = (hour >= 18) ? 3 : (hour >= 12 ? 2 : 1);

        String jsonGanchos = "";
        String obsGanchos = "";
        if (!ganchos.isEmpty()) {
            StringBuilder sb = new StringBuilder(", \"capacetes\": {\"arrayValue\": {\"values\": [");
            for(int i=0; i<ganchos.size(); i++) {
                sb.append("{\"integerValue\": \"").append(ganchos.get(i)).append("\"}").append(i == ganchos.size()-1 ? "" : ",");
            }
            sb.append("]}}, \"capacete\": {\"integerValue\": \"").append(ganchos.get(0)).append("\"}");
            jsonGanchos = sb.toString();
            obsGanchos = " (Capacetes Ganchos: " + ganchos.toString().replace("[", "").replace("]", "") + ")";
        }

        String obs = "Check-in Automático via Terminal" + obsGanchos;
        final String stayId = UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        long now = System.currentTimeMillis();
        String json = "{\"fields\": {\"id\": {\"stringValue\": \"" + stayId + "\"}, \"mensalIstaIdRef\": {\"stringValue\": \"" + tempMensalistaId + "\"}, \"placa\": {\"stringValue\": \"" + placa + "\"}, \"entradaTimestamp\": {\"integerValue\": \"" + now + "\"}, \"timestamp\": {\"integerValue\": \"" + now + "\"}, \"updatedAt\": {\"integerValue\": \"" + now + "\"}, \"veiculoTipo\": {\"integerValue\": \"" + veiculoTipo + "\"}, \"status\": {\"integerValue\": \"0\"}, \"isPago\": {\"booleanValue\": true}, \"valorCobrado\": {\"integerValue\": \"0\"}, \"entryPeriod\": {\"integerValue\": \"" + entryPeriod + "\"}, \"observacoes\": {\"stringValue\": \"" + obs + "\"}" + jsonGanchos + "}}";
        
        firebase.registerCheckIn(stayId, json, new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String result) {
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (activeSessionId != sessionId) return;
                        String infoVeiculo = (veiculoTipo == 1 ? "da sua moto " : (veiculoTipo == 3 ? "da sua bike " : "do seu carro ")) + (placa.isEmpty() ? "" : "de placa " + placa);
                        // Libera a reserva local e no Firestore após confirmação
                        for (Integer gId : ganchos) {
                            firebase.limparReserva(gId, new FirebaseRestClient.AuthRetryCallback() {
                                @Override public void onSuccess(String s) {}
                                @Override public void onFailure(int c, String e) {}
                            });
                        }
                        ganchosReservados.removeAll(ganchos);
                        voice.speak("Sucesso! Boa aula.", "ACTION_RESET_SCAN", false);
                        
                        // Sempre mostra o modal de sucesso visual agora
                        dialogCapacetes.setVisibility(View.GONE);
                        dialogFormPlaca.setVisibility(View.GONE);
                        dialogVeiculos.setVisibility(View.GONE);
                        
                        tvGenericTitle.setText("ENTRADA LIBERADA! ✅");
                        String msgSucesso = "Oi, " + tempPrimeiroNome + "!\nPlaca " + placa;
                        if (veiculoTipo == 1 && !ganchos.isEmpty()) {
                            msgSucesso += "\nCapacete(s) no(s) gancho(s): " + ganchos.toString().replace("[", "").replace("]", "");
                        }
                        tvGenericInfo.setText(msgSucesso);
                        animarAparecimento(qrOverlay);
                        animarAparecimento(dialogGenericSuccess);
                        
                        // Safety fallback em 20s caso a voz falhe
                        // Reduz tempo para 4s para maior agilidade em todos os casos
                        mainHandler.postDelayed(new Runnable() { @Override public void run() { resetStates(); scanner.setScanning(true); } }, 4000);
                        
                        Log.i("MainActivity", "Check-in successful for " + placa);
                    }
                });
            }
            @Override public void onFailure(int code, String error) { 
                if (activeSessionId != sessionId) return;
                tratarErroTransparente(code, error); 
            }
        });
    }

    private void realizarCheckOut(final int sessionId) throws Exception {
        JSONObject f = tempActiveStay.getJSONObject("fields");
        int tipo = Integer.parseInt(f.getJSONObject("veiculoTipo").getString("integerValue"));
        String stayId = tempActiveStay.getString("name").substring(tempActiveStay.getString("name").lastIndexOf("/") + 1);
        final String placa = getJSONString(f, "placa", "");
        
        runOnUiThread(new Runnable() { @Override public void run() { tvInterativoStatus.setText("Registrando saída..."); tvInterativoStatus.setVisibility(View.VISIBLE); } });

        long now = System.currentTimeMillis();
        String json = "{\"fields\": {\"saidaTimestamp\": {\"integerValue\": \"" + now + "\"}, \"timestamp\": {\"integerValue\": \"" + now + "\"}, \"updatedAt\": {\"integerValue\": \"" + now + "\"}, \"status\": {\"integerValue\": \"1\"}, \"isPago\": {\"booleanValue\": true}, \"valorCobrado\": {\"integerValue\": \"0\"}, \"formaPagamento\": {\"integerValue\": \"5\"}}}";
        
        if (tipo == 1) { 
            String ganchosStr = "nenhum";
            if (f.has("capacetes")) {
                JSONArray caps = f.getJSONObject("capacetes").getJSONObject("arrayValue").getJSONArray("values");
                List<String> list = new ArrayList<String>();
                for(int i=0; i<caps.length(); i++) list.add(caps.getJSONObject(i).getString("integerValue"));
                ganchosStr = list.toString().replace("[", "").replace("]", "");
            }
            pendingData = ganchosStr;
            final String finalGanchos = ganchosStr;
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    animarAparecimento(qrOverlay);
                    animarAparecimento(dialogCheckoutMoto);
                    if (finalGanchos.equals("nenhum")) {
                        tvGanchosCheckout.setVisibility(View.GONE);
                    } else {
                        tvGanchosCheckout.setVisibility(View.VISIBLE);
                        tvGanchosCheckout.setText("Não esqueça seu capacete\nno(s) gancho(s): " + finalGanchos);
                    }
                    if (tvMotoCheckoutInfo != null) {
                        tvMotoCheckoutInfo.setText("Oi, " + tempPrimeiroNome + "!\nPlaca " + placa);
                    }
                    tvStatus.setText("SAÍDA REALIZADA");
                }
            });
            String msgSaidaHead = "Sucesso! " + getGreeting() + ". ";
            if (!ganchosStr.equals("nenhum")) {
                msgSaidaHead += "Pegue os capacetes nos ganchos " + ganchosStr + ".";
            }
            voice.speak(msgSaidaHead, "ACTION_RESET_SCAN", false);
            
            mainHandler.postDelayed(new Runnable() { @Override public void run() { resetStates(); scanner.setScanning(true); } }, 4000);
            
        } else {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    if (activeSessionId != sessionId) return;
                    tvGenericTitle.setText("SAÍDA CONFIRMADA! ✅");
                    tvGenericInfo.setText("Valeu, " + tempPrimeiroNome + "!\nPlaca " + placa);
                    animarAparecimento(qrOverlay);
                    animarAparecimento(dialogGenericSuccess);
                    tvStatus.setText("SAÍDA REALIZADA");
                }
            });
            voice.speak("Sucesso! " + getGreeting() + ".", "ACTION_CHECKOUT_SUCCESS", false);
            mainHandler.postDelayed(new Runnable() { @Override public void run() { resetStates(); scanner.setScanning(true); } }, 4000);
        }

        firebase.patchDocument("patio_diarias", stayId, json, new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String r) { 
                if (activeSessionId != sessionId) return;
                Log.i("MainActivity", "Check-out success"); 
            }
            @Override public void onFailure(int code, String error) { 
                if (activeSessionId != sessionId) return;
                Log.e("MainActivity", "Check-out fail: " + code); 
            }
        });
    }

    private void resetStates() {
        activeSessionId++; // Invalida callbacks pendentes
        final int currentId = activeSessionId;
        
        // Limpar todos os timers pendentes (Countdown, Auto-hide, etc.)
        mainHandler.removeCallbacksAndMessages(null);
        qrCountdownRunnable = null;
        formCountdownRunnable = null;
        animarProgresso(false);
        resetInactivityTimer();

        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (activeSessionId != currentId) return;
                
                // Limpa qualquer reserva pendente no Firestore caso o fluxo seja resetado/cancelado
                if (tempGanchos != null && !tempGanchos.isEmpty()) {
                    for (final Integer gId : tempGanchos) {
                        firebase.limparReserva(gId, new FirebaseRestClient.AuthRetryCallback() {
                            @Override public void onSuccess(String s) {}
                            @Override public void onFailure(int c, String e) {}
                        });
                    }
                    tempGanchos.clear();
                }

                tempMensalistaId = null;
                tempNomeMensalista = null;
                tempPrimeiroNome = null;
                tempPlaca = null;
                tempVeiculos = null;
                tempActiveStay = null;
                isDiaristaFlow = false;

                qrOverlay.setVisibility(View.GONE);
                dialogFormPlaca.setVisibility(View.GONE);
                dialogPlanoVencido.setVisibility(View.GONE);
                dialogGenericSuccess.setVisibility(View.GONE);
                dialogAvisoGeral.setVisibility(View.GONE);
                dialogQrFinal.setVisibility(View.GONE);
                dialogVeiculos.setVisibility(View.GONE);
                dialogCapacetes.setVisibility(View.GONE);
                dialogCheckoutMoto.setVisibility(View.GONE);
                dialogTipoCadastro.setVisibility(View.GONE);
                dialogDiaristaPix.setVisibility(View.GONE);
                tvInterativoStatus.setVisibility(View.GONE);
                tvGanchosSugeridos.setVisibility(View.GONE);
                findViewById(R.id.btnConfirmarCheckinMoto).setVisibility(View.GONE);
                tvStatus.setText("Aguardando QR Code...");
                tvInstrucao.setText("Posicione cartão ou celular à DIREITA.");
                pendingData = null;
                ganchosReservados.clear(); 
            }
        });
    }

    private void logout() {
        getSharedPreferences("TerminalPrefs", MODE_PRIVATE).edit().putBoolean("isLoggedIn", false).apply();
        Intent intent = new Intent(this, LoginActivity.class);
        startActivity(intent);
        finish();
    }

    private void showError(final String msg) {
        runOnUiThread(new Runnable() {
            @Override public void run() { Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show(); voice.speak(msg); }
        });
    }

    private void abrirFormularioPlaca() {
        resetStates();
        scanner.setScanning(false);
        etPlacaTexto.setText("");
        animarAparecimento(qrOverlay);
        animarAparecimento(dialogFormPlaca);
        voice.speak(getGreeting() + ". Segura as pontas. Escolha o tipo do veículo e digite a placa aí na tela pra gente.");
        
        formTimeLeft = 45;
        if (etPlacaTexto.getTag() == null) {
            etPlacaTexto.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { formTimeLeft = 45; }
                @Override public void afterTextChanged(android.text.Editable s) {}
            });
            etPlacaTexto.setTag("timer_reset_added");
        }
        
        formCountdownRunnable = new Runnable() {
            @Override
            public void run() {
                formTimeLeft--;
                if (formTimeLeft <= 0) {
                    resetStates();
                    scanner.setScanning(true);
                    voice.speak("Tempo esgotado. Voltando para o início.");
                } else {
                    mainHandler.postDelayed(this, 1000);
                }
            }
        };
        mainHandler.postDelayed(formCountdownRunnable, 1000);
    }

    private void gerarNovoCadastro(final String placa) {
        resetStates();
        tempPlaca = placa; // Garantindo que a placa do novo cadastro seja salva
        final int sessionId = activeSessionId;
        int tipo = (pendingData != null && pendingData instanceof Integer) ? (Integer)pendingData : 2;
        final int finalTipo = tipo;
        voice.speak("Beleza. Recebi a placa " + placa + ". Só um momento que vou preparar seu acesso.");
        firebase.checkPlateStatus(placa, new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String body) {
                if (activeSessionId != sessionId) return;
                if (body.contains("\"document\"")) {
                    voice.speak("Opa. Essa placa já tá cadastrada como mensalista. Usa seu código original ou fala com a gente ali no balcão.");
                } else {
                    prosseguirComRegistro(placa, finalTipo, sessionId);
                }
            }
            @Override public void onFailure(int code, String error) { 
                if (activeSessionId != sessionId) return;
                prosseguirComRegistro(placa, finalTipo, sessionId); 
            }
        });
    }

    private void prosseguirComRegistro(final String placa, final int tipo, final int sessionId) {
        final String token = firebase.generateQrToken();
        firebase.registerPending(token, placa, tipo, new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String result) {
                if (activeSessionId != sessionId) return;
                runOnUiThread(new Runnable() {
                    @Override public void run() { 
                        if (activeSessionId != sessionId) return;
                        mostrarQrCode(token); 
                        String msg = "Tudo certo! Aponte a câmera para o código, finalize o cadastro e passe no atendimento para ativar seu acesso.";
                        voice.speak(msg, "generic", false);
                    }
                });
            }
            @Override public void onFailure(int code, String error) { 
                if (activeSessionId != sessionId) return;
                tratarErroTransparente(code, error); 
            }
        });
    }

    private void mostrarQrCode(String token) {
        if (formCountdownRunnable != null) {
            mainHandler.removeCallbacks(formCountdownRunnable);
            formCountdownRunnable = null;
        }
        String link = "https://api.empresa-cliente.com/?t=" + token;
        try {
            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix matrix = writer.encode(link, BarcodeFormat.QR_CODE, 250, 250);
            Bitmap bmp = Bitmap.createBitmap(matrix.getWidth(), matrix.getHeight(), Bitmap.Config.RGB_565);
            for (int x = 0; x < matrix.getWidth(); x++) for (int y = 0; y < matrix.getHeight(); y++) bmp.setPixel(x, y, matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
            ivQrCode.setImageBitmap(bmp);
            dialogFormPlaca.setVisibility(View.GONE);
            animarAparecimento(qrOverlay);
            dialogQrFinal.setVisibility(View.VISIBLE);
            
            qrTimeLeft = 30;
            tvContagemRegressiva.setText("O código expira em 30 segundos...");
            qrCountdownRunnable = new Runnable() {
                @Override
                public void run() {
                    qrTimeLeft--;
                    if (qrTimeLeft <= 0) {
                        resetStates();
                        scanner.setScanning(true);
                        voice.speak("O tempo do código expirou.");
                    } else {
                        if (qrTimeLeft == 10) {
                            voice.speak("Atenção. Seu tempo para escanear o código está acabando.");
                        }
                        tvContagemRegressiva.setText(String.format("O código expira em %d segundos...", qrTimeLeft));
                        mainHandler.postDelayed(this, 1000);
                    }
                }
            };
            mainHandler.postDelayed(qrCountdownRunnable, 1000);
            
        } catch (Exception e) {}
    }

    private void abrirCameraComSeguranca() {
        try {
            if (mCamera == null) {
                mCamera = Camera.open(currentCameraId);
                mCamera.setDisplayOrientation(0);
                mPreview.setCamera(mCamera, scanner);
                cameraRetryCount = 0; // Sucesso
            }
        } catch (Exception e) {
            Log.e("MainActivity", "Erro ao abrir câmera (Tentativa " + cameraRetryCount + "): " + e.getMessage());
            cameraRetryCount++;
            if (cameraRetryCount <= 5) {
                mainHandler.postDelayed(new Runnable() {
                    @Override public void run() { abrirCameraComSeguranca(); }
                }, 1000); // Espera 1 segundo para o sistema estabilizar
            } else {
                showError("Falha na Câmera. Verifique o Hardware.");
            }
        }
    }

    @Override 
    protected void onResume() { 
        super.onResume(); 
        scanner.setScanning(true); 
        cameraRetryCount = 0;
        abrirCameraComSeguranca();
        resetInactivityTimer(); 
        if (networkReceiver == null) networkReceiver = new NetworkChangeReceiver();
        registerReceiver(networkReceiver, new android.content.IntentFilter(android.net.ConnectivityManager.CONNECTIVITY_ACTION));
    }

    @Override 
    protected void onPause() { 
        super.onPause(); 
        if (mCamera != null) { 
            mCamera.setPreviewCallback(null); 
            mCamera.stopPreview(); 
            mCamera.release(); 
            mCamera = null; 
        } 
        mainHandler.removeCallbacksAndMessages(null); 
        if (networkReceiver != null) {
            try { unregisterReceiver(networkReceiver); } catch (Exception e) {}
        }
    }

    // --- MOTOR PREMIUM V5.0 ---

    private void resetInactivityTimer() {
        if (hibernateRunnable == null) {
            hibernateRunnable = new Runnable() { @Override public void run() { setHibernated(true); } };
        }
        mainHandler.removeCallbacks(hibernateRunnable);
        mainHandler.postDelayed(hibernateRunnable, 5 * 60 * 1000); // 5 minutos
    }

    private void wakeUp() {
        if (!isHibernated) return;
        setHibernated(false);
    }

    private void setHibernated(final boolean state) {
        if (isHibernated == state) return; // Idempotência
        isHibernated = state;
        
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (state) {
                    setBrilho(isNoite() ? 0.3f : 0.5f);
                } else {
                    setBrilho(1.0f);
                    resetInactivityTimer();
                }
            }
        });
    }

    private void iniciarAnimacaoRespiracao() {
        // Removido para evitar crash no Android 4
    }


    private void animarScannerGlow() {
        scannerBorder.setBackgroundResource(R.drawable.scanner_border_green);
        scannerBorder.animate().cancel();
        scannerBorder.animate().scaleX(1.15f).scaleY(1.15f).setDuration(200)
            .setListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) {
                    scannerBorder.animate().scaleX(1.0f).scaleY(1.0f).setDuration(200)
                        .setListener(new AnimatorListenerAdapter() {
                            @Override public void onAnimationEnd(Animator animation) {
                                scannerBorder.setBackgroundResource(R.drawable.scanner_border);
                            }
                        }).start();
                }
            }).start();
    }

    private void animarProgresso(boolean show) {
        if (show) {
            premiumProgressBar.setVisibility(View.VISIBLE);
            if (progressAnimator != null) progressAnimator.cancel();
            
            final int screenWidth = getWindowManager().getDefaultDisplay().getWidth();
            progressAnimator = ValueAnimator.ofInt(0, screenWidth);
            progressAnimator.setDuration(3000);
            progressAnimator.setRepeatCount(ValueAnimator.INFINITE);
            progressAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator animation) {
                    int val = (Integer) animation.getAnimatedValue();
                    ViewGroup.LayoutParams lp = premiumProgressBar.getLayoutParams();
                    lp.width = val;
                    premiumProgressBar.setLayoutParams(lp);
                }
            });
            progressAnimator.start();
        } else {
            if (progressAnimator != null) progressAnimator.cancel();
            premiumProgressBar.setVisibility(View.GONE);
        }
    }

    private void setBrilho(float level) {
        try {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = level;
            getWindow().setAttributes(lp);
        } catch (Exception e) {}
    }

    private String getGreeting() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hour >= 6 && hour < 12) return "Bom dia";
        if (hour >= 12 && hour < 18) return "Boa tarde";
        return "Boa noite";
    }

    private boolean isNoite() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return (hour >= 18 || hour < 6);
    }

    private void animarAparecimento(final View view) {
        if (view.getVisibility() == View.VISIBLE && view.getAlpha() == 1f) return;
        view.setVisibility(View.VISIBLE);
        view.setAlpha(0f);
        view.setScaleX(0.9f);
        view.setScaleY(0.9f);
        view.animate().cancel();
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(200)
            .setInterpolator(new android.view.animation.DecelerateInterpolator())
            .setListener(null)
            .start();
    }

    // --- LÓGICA DE ATUALIZAÇÃO OTA (ZIP BASED) ---

    private void checkForUpdates(final boolean manualCheck) {
        // Alinhado ao estilo do POS, mas agora com site dedicado:
        String url = "https://api.empresa-cliente.com/update-terminal.json";
        
        Request request = new Request.Builder().url(url).build();
        firebase.getOkHttpClient().newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e("OTA", "Falha ao verificar atualizações no Hosting", e);
                if (manualCheck) {
                    runOnUiThread(new Runnable() { @Override public void run() { Toast.makeText(MainActivity.this, "Erro de rede ao verificar.", Toast.LENGTH_SHORT).show(); } });
                }
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (!response.isSuccessful()) {
                    if (manualCheck) {
                        runOnUiThread(new Runnable() { @Override public void run() { Toast.makeText(MainActivity.this, "Erro no servidor de atualização.", Toast.LENGTH_SHORT).show(); } });
                    }
                    return;
                }
                try {
                    String body = response.body().string();
                    JSONObject obj = new JSONObject(body);
                    
                    final int serverVersion = obj.getInt("versionCode");
                    updateApkUrl = obj.getString("zipUrl");
                    
                    int currentVersion = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
                    
                    if (serverVersion > currentVersion) {
                        runOnUiThread(new Runnable() { @Override public void run() { 
                            ivUpdateNotice.setAlpha(1.0f);
                            dialogUpdateFlow.setVisibility(View.VISIBLE);
                            resetInactivityTimer();
                            Log.i("OTA", "Nova versão disponível no Hosting: " + serverVersion);
                        } });
                    } else if (manualCheck) {
                        runOnUiThread(new Runnable() { @Override public void run() { 
                            Toast.makeText(MainActivity.this, "O aplicativo já está na versão mais recente!", Toast.LENGTH_LONG).show();
                        } });
                    }
                } catch (Exception e) { 
                    if (manualCheck) {
                        runOnUiThread(new Runnable() { @Override public void run() { Toast.makeText(MainActivity.this, "Erro processando dados da atualização.", Toast.LENGTH_SHORT).show(); } });
                    }
                    Log.e("OTA", "Erro ao processar JSON de update", e); 
                }
            }
        });
    }

    private String placaSalvaTemporaria() {
        return etPlacaTexto.getText().toString().trim().toUpperCase();
    }

    private void fetchPrecosConfig() {
        firebase.authenticatedGet("https://firestore.googleapis.com/v1/projects/ParaFatec-smartparking/databases/(default)/documents/configuracoes/tabela_atual", new FirebaseRestClient.AuthRetryCallback() {
            @Override
            public void onSuccess(String body) {
                try {
                    JSONObject obj = new JSONObject(body);
                    JSONObject fields = obj.getJSONObject("fields");
                    
                    // Detecção de período (Diurno/Noturno)
                    int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
                    // Por padrão, noturno é das 18h às 6h se não houver config específica
                    boolean isNoturno = hour >= 18 || hour < 6;
                    
                    if (isNoturno) {
                        valorDiaristaCarro = getJSONDouble(fields, "carroNoturno", 0.0);
                        valorDiaristaMoto = getJSONDouble(fields, "motoNoturno", 0.0);
                        valorDiaristaBicicleta = getJSONDouble(fields, "bicicletaNoturno", 0.0);
                    } else {
                        valorDiaristaCarro = getJSONDouble(fields, "carroDiurno", 0.0);
                        valorDiaristaMoto = getJSONDouble(fields, "motoDiurno", 0.0);
                        valorDiaristaBicicleta = getJSONDouble(fields, "bicicletaDiurno", 0.0);
                    }
                    
                    // Fallback para diurno se noturno estiver zerado
                    if (valorDiaristaCarro == 0) valorDiaristaCarro = getJSONDouble(fields, "carroDiurno", 0.0);
                    if (valorDiaristaMoto == 0) valorDiaristaMoto = getJSONDouble(fields, "motoDiurno", 0.0);
                    if (valorDiaristaBicicleta == 0) valorDiaristaBicicleta = getJSONDouble(fields, "bicicletaDiurno", 0.0);
                    
                    cobrarMensalistaForaDoDia = getJSONBoolean(fields, "cobrarMensalistaForaDoDia", false);
                    diariaExtraMensalistaCarro = getJSONDouble(fields, "diariaExtraMensalistaCarro", 0.0);
                    diariaExtraMensalistaMoto = getJSONDouble(fields, "diariaExtraMensalistaMoto", 0.0);
                    diariaExtraMensalistaBicicleta = getJSONDouble(fields, "diariaExtraMensalistaBicicleta", 0.0);
                    
                    firebase.authenticatedGet("https://firestore.googleapis.com/v1/projects/ParaFatec-smartparking/databases/(default)/documents/configuracoes/global", new FirebaseRestClient.AuthRetryCallback() {
                        @Override public void onSuccess(String bodyGlobal) {
                            try {
                                JSONObject fieldsGlobal = new JSONObject(bodyGlobal).getJSONObject("fields");
                                chavePixTerminal = getJSONString(fieldsGlobal, "chavePix", "");
                            } catch (Exception e) {}
                        }
                        @Override public void onFailure(int code, String error) {}
                    });
                } catch (Exception e) {
                    Log.e("MainActivity", "Erro parse config precos", e);
                }
            }
            @Override
            public void onFailure(int code, String error) {
                Log.e("MainActivity", "Erro fetch config precos: " + code);
            }
        });
    }

    private double getJSONDouble(JSONObject fields, String key, double fallback) {
        if (!fields.has(key)) return fallback;
        try {
            JSONObject field = fields.getJSONObject(key);
            if (field.has("doubleValue")) return field.getDouble("doubleValue");
            if (field.has("integerValue")) return Double.parseDouble(field.getString("integerValue"));
        } catch (Exception e) {}
        return fallback;
    }

    private boolean getJSONBoolean(JSONObject fields, String key, boolean fallback) {
        if (!fields.has(key)) return fallback;
        try {
            JSONObject field = fields.getJSONObject(key);
            if (field.has("booleanValue")) return field.getBoolean("booleanValue");
        } catch (Exception e) {}
        return fallback;
    }

    private android.graphics.Bitmap gerarPixEMVCo(double valor, String chavePix) {
        if (chavePix == null || chavePix.isEmpty()) return null;
        try {
            String payload = "00020101021126" + String.format(java.util.Locale.US, "%02d", 22 + chavePix.length()) + "0014br.gov.bcb.pix01" + String.format(java.util.Locale.US, "%02d", chavePix.length()) + chavePix + "52040000530398654" + String.format(java.util.Locale.US, "%02d", String.format(java.util.Locale.US, "%.2f", valor).length()) + String.format(java.util.Locale.US, "%.2f", valor) + "5802BR5909PARAFATEC6009SAO PAULO62070503***6304";
            
            int crc = 0xFFFF;
            for (int i = 0; i < payload.length(); i++) {
                crc ^= payload.charAt(i) << 8;
                for (int j = 0; j < 8; j++) {
                    if ((crc & 0x8000) != 0) crc = (crc << 1) ^ 0x1021;
                    else crc <<= 1;
                }
            }
            crc &= 0xFFFF;
            payload += String.format(java.util.Locale.US, "%04X", crc);
            
            com.google.zxing.Writer writer = new com.google.zxing.qrcode.QRCodeWriter();
            com.google.zxing.common.BitMatrix bitMatrix = writer.encode(payload, com.google.zxing.BarcodeFormat.QR_CODE, 512, 512);
            int width = bitMatrix.getWidth();
            int height = bitMatrix.getHeight();
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.RGB_565);
            for (int x = 0; x < width; x++){
                for (int y = 0; y < height; y++){
                    bmp.setPixel(x, y, bitMatrix.get(x,y) ? android.graphics.Color.BLACK : android.graphics.Color.WHITE);
                }
            }
            return bmp;
        } catch (Exception e) {
            Log.e("MainActivity", "Erro gerar PIX", e);
            return null;
        }
    }

    private void gerarDiarista(final String placa, final boolean isPago, final Integer formaPagamento, final List<Integer> ganchos) {
        if (placa.isEmpty()) return;
        resetStates();
        scanner.setScanning(false);
        tvInterativoStatus.setText("Gerando registro...");
        tvInterativoStatus.setVisibility(View.VISIBLE);
        
        final String docId = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        long now = System.currentTimeMillis();
        int tipo = (pendingData != null && pendingData instanceof Integer) ? (Integer) pendingData : 2;
        double valor = tipo == 1 ? valorDiaristaMoto : (tipo == 3 ? valorDiaristaBicicleta : valorDiaristaCarro);
        
        String jsonGanchos = "";
        if (ganchos != null && !ganchos.isEmpty()) {
            StringBuilder sb = new StringBuilder(", \"capacetes\": {\"arrayValue\": {\"values\": [");
            for(int i=0; i<ganchos.size(); i++) {
                sb.append("{\"integerValue\": \"").append(ganchos.get(i)).append("\"}").append(i == ganchos.size()-1 ? "" : ",");
            }
            sb.append("]}}, \"capacete\": {\"integerValue\": \"").append(ganchos.get(0)).append("\"}");
            jsonGanchos = sb.toString();
        }

        String fieldsStr = "\"placa\": {\"stringValue\": \"" + placa + "\"}," +
                           "\"veiculoTipo\": {\"integerValue\": \"" + tipo + "\"}," +
                           "\"entradaTimestamp\": {\"integerValue\": \"" + now + "\"}," +
                           "\"valorDiariaEntrada\": {\"doubleValue\": " + valor + "}," +
                           "\"status\": {\"integerValue\": \"0\"}," +
                           "\"origem\": {\"stringValue\": \"terminal\"}," +
                           "\"impresso\": {\"booleanValue\": false}," +
                           "\"isPago\": {\"booleanValue\": " + isPago + "}" + jsonGanchos;
        if (isPago && formaPagamento != null) {
            fieldsStr += ",\"formaPagamento\": {\"integerValue\": \"" + formaPagamento + "\"}";
        }
        
        String json = "{\"fields\": {" + fieldsStr + "}}";
        
        String suffix = "";
        SharedPreferences prefs = getSharedPreferences("TerminalPrefs", MODE_PRIVATE);
        if (prefs.getBoolean("isDemoMode", false)) suffix = "_demo";
        
        firebase.authenticatedPatch("https://firestore.googleapis.com/v1/projects/ParaFatec-smartparking/databases/(default)/documents/patio_diarias" + suffix + "/" + docId, json, new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String result) {
                runOnUiThread(new Runnable() { @Override public void run() {
                    tvGenericTitle.setText("SUCESSO! ✅");
                    String msg = "Sua entrada avulsa foi registrada.\nPlaca " + placa;
                    if (isPago) {
                        msg += "\nPagamento via PIX confirmado!";
                    } else {
                        msg += "\nRetire seu recibo no caixa.";
                    }
                    tvGenericInfo.setText(msg);
                    animarAparecimento(qrOverlay);
                    animarAparecimento(dialogGenericSuccess);
                    
                    // Limpar reservas de ganchos no Firestore
                    if (ganchos != null) {
                        for (Integer gId : ganchos) {
                            firebase.limparReserva(gId, new FirebaseRestClient.AuthRetryCallback() {
                                @Override public void onSuccess(String s) {}
                                @Override public void onFailure(int c, String e) {}
                            });
                        }
                    }

                    voice.speak("Sucesso! Pode avançar. " + (isPago ? "" : "Não esqueça de pegar o recibo impresso no balcão para garantir sua saída."), "ACTION_RESET_SCAN", false);
                    mainHandler.postDelayed(new Runnable() { @Override public void run() { resetStates(); scanner.setScanning(true); } }, 4000);
                }});
            }
            @Override public void onFailure(int code, String error) {
                tratarErroTransparente(code, error);
            }
        });
    }

    private void cleanupOldUpdates() {
        File dir = getExternalFilesDir(null);
        if (dir != null) {
            File zip = new File(dir, "update.zip");
            File apk = new File(dir, "update.apk");
            if (zip.exists()) zip.delete();
            if (apk.exists()) apk.delete();
            Log.i("OTA", "Arquivos temporários de atualização limpos.");
        }
    }

    private void startUpdateProcess(final String url) {
        isUpdateDownloading = true;
        pbUpdateProgress.setVisibility(View.VISIBLE);
        pbUpdateProgress.setIndeterminate(true);
        tvUpdateDetails.setText("Baixando atualização segura...");
        
        Request request = new Request.Builder().url(url).build();
        firebase.getOkHttpClient().newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                runOnUiThread(new Runnable() { @Override public void run() {
                    Toast.makeText(MainActivity.this, "Erro no download: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    pbUpdateProgress.setVisibility(View.GONE);
                    isUpdateDownloading = false;
                } });
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (!response.isSuccessful()) {
                    onFailure(call, new IOException("Erro " + response.code()));
                    return;
                }
                
                File dir = getExternalFilesDir(null);
                final File zipFile = new File(dir, "update.zip");
                final File apkFile = new File(dir, "update.apk");
                
                InputStream is = response.body().byteStream();
                FileOutputStream fos = new FileOutputStream(zipFile);
                byte[] buffer = new byte[8192];
                int read;
                while ((read = is.read(buffer)) != -1) {
                    fos.write(buffer, 0, read);
                }
                fos.flush();
                fos.close();
                is.close();

                runOnUiThread(new Runnable() { @Override public void run() {
                    tvUpdateDetails.setText("Extraindo arquivos...");
                } });

                if (unzip(zipFile, apkFile)) {
                    runOnUiThread(new Runnable() { @Override public void run() {
                        tvUpdateDetails.setText("Pronto para instalar!");
                        pbUpdateProgress.setVisibility(View.GONE);
                        promptInstall(apkFile);
                        isUpdateDownloading = false;
                    } });
                } else {
                    runOnUiThread(new Runnable() { @Override public void run() {
                        Toast.makeText(MainActivity.this, "Erro ao extrair ZIP", Toast.LENGTH_LONG).show();
                        isUpdateDownloading = false;
                    } });
                }
            }
        });
    }

    private boolean unzip(File zipFile, File targetApk) {
        try {
            ZipInputStream zis = new ZipInputStream(new java.io.FileInputStream(zipFile));
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                if (ze.getName().endsWith(".apk")) {
                    FileOutputStream fos = new FileOutputStream(targetApk);
                    byte[] buffer = new byte[8192];
                    int len;
                    while ((len = zis.read(buffer)) > 0) {
                        fos.write(buffer, 0, len);
                    }
                    fos.close();
                    zis.closeEntry();
                    zis.close();
                    return true;
                }
            }
            zis.close();
        } catch (Exception e) {
            Log.e("OTA", "Erro unzip", e);
        }
        return false;
    }

    private void promptInstall(File apkFile) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Uri apkUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", apkFile);
            intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            intent.setDataAndType(Uri.fromFile(apkFile), "application/vnd.android.package-archive");
        }
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
    }

    private void checkPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            String[] permissions = {
                Manifest.permission.CAMERA,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
                Manifest.permission.READ_EXTERNAL_STORAGE
            };
            
            boolean needsRequest = false;
            for (String perm : permissions) {
                if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
                    needsRequest = true;
                    break;
                }
            }
            
            if (needsRequest) {
                ActivityCompat.requestPermissions(this, permissions, 100);
            }
        }
    }

    private NetworkChangeReceiver networkReceiver;

    private class NetworkChangeReceiver extends android.content.BroadcastReceiver {
        @Override
        public void onReceive(android.content.Context context, Intent intent) {
            if (android.net.ConnectivityManager.CONNECTIVITY_ACTION.equals(intent.getAction())) {
                android.net.ConnectivityManager cm = (android.net.ConnectivityManager) context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
                android.net.NetworkInfo activeNetwork = cm.getActiveNetworkInfo();
                boolean isConnected = activeNetwork != null && activeNetwork.isConnectedOrConnecting();
                if (isConnected) {
                    Log.i("MainActivity", "Conexão restaurada. Atualizando token Firebase silenciosamente.");
                    if (firebase != null) {
                        firebase.refreshIdToken(new okhttp3.Callback() {
                            @Override public void onFailure(okhttp3.Call call, java.io.IOException e) {}
                            @Override public void onResponse(okhttp3.Call call, okhttp3.Response response) throws java.io.IOException {}
                        });
                    }
                }
            }
        }
    }

}
