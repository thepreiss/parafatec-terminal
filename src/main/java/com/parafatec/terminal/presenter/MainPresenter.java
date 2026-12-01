package com.parafatec.terminal.presenter;

import android.os.Handler;
import android.os.Looper;

import com.parafatec.terminal.contract.MainContract;
import com.parafatec.terminal.MainActivity;
import com.parafatec.terminal.network.FirebaseRestClient;
import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.UUID;

public class MainPresenter implements MainContract.Presenter {

    private MainContract.View view;
    private FirebaseRestClient firebase;
    private Handler mainHandler = new Handler(Looper.getMainLooper());

    private String tempMensalistaId;
    private String tempNomeMensalista;
    private String tempPrimeiroNome;
    private boolean tempIsMensalistaUsoExtra = false;
    private JSONArray tempVeiculos;
    private JSONObject tempActiveStay;

    public MainPresenter(FirebaseRestClient client) {
        this.firebase = client;
    }

    @Override
    public void attachView(MainContract.View view) {
        this.view = view;
    }

    @Override
    public void detachView() {
        this.view = null;
    }

    @Override
    public void processQrCode(final String rawToken) {
        if (view == null) return;
        view.speak("Só um segundo. Tô conferindo seu código aqui.", "ACTION_CONSULTING", true);
        view.showLoading("Identificando...", "Buscando no sistema...");

        firebase.findMensalistaByToken(rawToken, new FirebaseRestClient.AuthRetryCallback() {
            @Override
            public void onSuccess(String body) {
                if (body.contains("\"document\"")) {
                    processarMensalista(body);
                } else {
                    buscarDiarista(rawToken);
                }
            }

            @Override
            public void onFailure(int code, String error) {
                handleNetworkError(code, error);
            }
        });
    }

    private void buscarDiarista(final String rawToken) {
        firebase.getDiaristaById(rawToken, new FirebaseRestClient.AuthRetryCallback() {
            @Override
            public void onSuccess(String body) {
                if (view != null) view.speak("Opa. Você é diarista, né? No momento, o totem atende apenas mensalistas. Chega ali no balcão que o pessoal te ajuda rapidinho.", "ACTION_REDIRECT_BALCAO", false);
            }
            @Override
            public void onFailure(int code, String error) {
                if (view == null) return;
                if (code == 404 || bodyContainsEmpty(error)) {
                    view.speak("Ih. Esse código não funcionou. Se você já for mensalista, tenta de novo. Se for novo por aqui, toca em Novo Cliente na tela.", "ACTION_INVALID", false);
                } else {
                    handleNetworkError(code, error);
                }
            }
        });
    }

    private void processarMensalista(String body) {
        try {
            JSONArray arr = new JSONArray(body);
            JSONObject doc = arr.getJSONObject(0).getJSONObject("document");
            final JSONObject fields = doc.getJSONObject("fields");
            
            String statusStr = fields.has("status") ? fields.getJSONObject("status").optString("stringValue", "") : "";
            if ("removido".equals(statusStr)) {
                if (view != null) view.speak("Ih. Esse código não funcionou. Se você já for mensalista, tenta de novo. Se for novo por aqui, toca em Novo Cliente na tela.", "ACTION_INVALID", false);
                return;
            }
            
            tempMensalistaId = doc.getString("name").substring(doc.getString("name").lastIndexOf("/") + 1);
            tempNomeMensalista = fields.getJSONObject("nome").optString("stringValue", "Mensalista");
            tempPrimeiroNome = tempNomeMensalista.trim();
            
            tempVeiculos = new JSONArray();
            if (fields.has("veiculos")) {
                tempVeiculos = fields.getJSONObject("veiculos").getJSONObject("arrayValue").getJSONArray("values");
            } else if (fields.has("veiculoPlaca")) {
                JSONObject mock = new JSONObject("{\"mapValue\":{\"fields\":{\"placa\":{\"stringValue\":\""+fields.getJSONObject("veiculoPlaca").getString("stringValue")+"\"},\"tipo\":{\"integerValue\":\"2\"}}}}");
                tempVeiculos.put(mock);
            }

            final int statusPagamento = getJSONInt(fields, "statusPagamento", 0);

            int currentDayOfWeek = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) - 1; // 0=Sun, 1=Mon, ..., 6=Sat
            boolean isDayAllowed = true;
            if (fields.has("diasPermitidos")) {
                isDayAllowed = false;
                try {
                    JSONArray arrDays = fields.getJSONObject("diasPermitidos").getJSONObject("arrayValue").getJSONArray("values");
                    for (int i=0; i<arrDays.length(); i++) {
                        if (arrDays.getJSONObject(i).optInt("integerValue", -1) == currentDayOfWeek) {
                            isDayAllowed = true;
                            break;
                        }
                    }
                } catch (Exception e) {}
            }
            tempIsMensalistaUsoExtra = !isDayAllowed && MainActivity.cobrarMensalistaForaDoDia;

            firebase.getLatestPayment(tempMensalistaId, new FirebaseRestClient.AuthRetryCallback() {
                @Override public void onSuccess(String payBody) {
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

                        continuarProcessamentoMensalista();
                    } catch (Exception e) {
                        continuarProcessamentoMensalista();
                    }
                }
                @Override public void onFailure(int code, String error) {
                    continuarProcessamentoMensalista();
                }
            });
        } catch (Exception e) { 
            if (view != null) { view.showError("Erro nos dados."); view.resetScanner(); } 
        }
    }

    private void bloquearPorVencimento() {
        if (view != null) {
            view.speak("Seu plano parece que já venceu, " + tempPrimeiroNome + ". Dá uma passadinha no atendimento, pra gente regularizar sua situação.", "ACTION_PLAN_EXPIRED", false);
            view.resetScanner();
        }
    }

    private void continuarProcessamentoMensalista() {
        firebase.findOpenStay(tempMensalistaId, new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String stayBody) {
                if (stayBody.contains("\"document\"")) {
                    try {
                        tempActiveStay = new JSONArray(stayBody).getJSONObject(0).getJSONObject("document");
                        mainHandler.post(new Runnable() { @Override public void run() { 
                            try { executarCheckOut(); } catch(Exception e) { if (view != null) { view.showError("Erro no pátio."); view.resetScanner(); } }
                        }});
                    } catch (Exception e) { if (view != null) { view.showError("Erro no pátio."); view.resetScanner(); } }
                } else {
                    mainHandler.post(new Runnable() { @Override public void run() { prepararCheckIn(); } });
                }
            }
            @Override public void onFailure(int code, String error) { handleNetworkError(code, error); }
        });
    }

    private void prepararCheckIn() {
        if (view == null) return;
        if (tempVeiculos.length() > 1) {
            view.speak("Oi, " + tempPrimeiroNome + ". Vi que você tem mais de um veículo cadastrado. Qual deles você tá usando hoje? Escolhe aí na tela.", "ACTION_SHOW_PLATES", false);
            view.showVehicleSelector(tempVeiculos);
        } else if (tempVeiculos.length() == 1) {
            try {
                JSONObject vFields = tempVeiculos.getJSONObject(0).getJSONObject("mapValue").getJSONObject("fields");
                String placa = getJSONString(vFields, "placa", "");
                int tipo = getJSONInt(vFields, "tipo", 2);
                selectVehicle(placa, tipo);
            } catch (Exception e) { 
                view.showError("Falha no veículo."); 
                view.resetScanner(); 
            }
        } else {
            view.showError("Cadastro sem placas."); view.resetScanner();
        }
    }

    @Override
    public void selectVehicle(String placa, int tipo) {
        if (view == null) return;
        if (tipo == 1) {
            view.speak("Beleza. Sua moto de placa " + placa + " foi identificada. " + tempPrimeiroNome + ", quer guardar os capacetes? Escolhe na tela.", "ACTION_SHOW_HELMETS", false);
            view.showHelmetSelector(tipo, placa);
        } else if (tipo == 3) {
            view.speak("Beleza. Sua bicicleta de identificação " + placa + " foi reconhecida. " + tempPrimeiroNome + ", pode entrar e boa aula.", "ACTION_CHECKIN_BIKE", false);
            confirmCheckIn(tipo, placa, 0, new ArrayList<Integer>());
        } else {
            confirmCheckIn(tipo, placa, 0, new ArrayList<Integer>());
        }
    }

    @Override
    public void requestHookSuggestion(final int tipo, final int qtd) {
        firebase.getTabelaAtual(new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String configBody) {
                int totalVagas = 20;
                try { totalVagas = Integer.parseInt(new JSONObject(configBody).getJSONObject("fields").getJSONObject("vagasCapacete").getString("integerValue")); } catch(Exception e){}
                final int finalTotal = totalVagas;

                firebase.getOccupiedHooks(new FirebaseRestClient.AuthRetryCallback() {
                    @Override public void onSuccess(String stays) {
                        List<Integer> ocupados = new ArrayList<Integer>();
                        try {
                            JSONArray arr = new JSONArray(stays);
                            for(int i=0; i<arr.length(); i++) {
                                JSONObject f = arr.getJSONObject(i).getJSONObject("document").getJSONObject("fields");
                                if (f.has("capacetes")) {
                                    JSONArray caps = f.getJSONObject("capacetes").getJSONObject("arrayValue").getJSONArray("values");
                                    for(int j=0; j<caps.length(); j++) ocupados.add(Integer.parseInt(caps.getJSONObject(j).getString("integerValue")));
                                } else if (f.has("capacete")) {
                                    ocupados.add(Integer.parseInt(f.getJSONObject("capacete").getString("integerValue")));
                                }
                            }
                        } catch(Exception e){}

                        final List<Integer> livres = new ArrayList<Integer>();
                        for(int i=1; i<=finalTotal; i++) if(!ocupados.contains(i)) livres.add(i);
                        
                        mainHandler.post(new Runnable() {
                            @Override public void run() {
                                List<Integer> sugeridos = new ArrayList<Integer>();
                                for(int i=0; i<Math.min(qtd, livres.size()); i++) sugeridos.add(livres.get(i));
                                if (view != null) {
                                    view.suggestHooks(sugeridos);
                                    view.speak("Tranquilo. Pode usar o gancho, " + sugeridos.toString() + ". Confirma ali no botão?", "generic", true);
                                }
                            }
                        });
                    }
                    @Override public void onFailure(int code, String error) { confirmCheckIn(tipo, "", qtd, new ArrayList<Integer>()); }
                });
            }
            @Override public void onFailure(int code, String error) { confirmCheckIn(tipo, "", qtd, new ArrayList<Integer>()); }
        });
    }

    @Override
    public void confirmCheckIn(final int veiculoTipo, final String placa, final int qtd, final List<Integer> ganchos) {
        if (view != null) { view.showLoading("Registrando entrada...", "Salvando..."); }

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
        
        boolean isPago = !tempIsMensalistaUsoExtra;
        double valorExtra = 0.0;
        if (tempIsMensalistaUsoExtra) {
            if (veiculoTipo == 1) valorExtra = MainActivity.diariaExtraMensalistaMoto;
            else if (veiculoTipo == 3) valorExtra = MainActivity.diariaExtraMensalistaBicicleta;
            else valorExtra = MainActivity.diariaExtraMensalistaCarro;
            
            obs += " (Uso Extra Mensalista)";
        }
        
        String json = "{\"fields\": {\"id\": {\"stringValue\": \"" + stayId + "\"}, \"mensalIstaIdRef\": {\"stringValue\": \"" + tempMensalistaId + "\"}, \"placa\": {\"stringValue\": \"" + placa + "\"}, \"entradaTimestamp\": {\"integerValue\": \"" + now + "\"}, \"timestamp\": {\"integerValue\": \"" + now + "\"}, \"updatedAt\": {\"integerValue\": \"" + now + "\"}, \"veiculoTipo\": {\"integerValue\": \"" + veiculoTipo + "\"}, \"status\": {\"integerValue\": \"0\"}, \"isPago\": {\"booleanValue\": " + isPago + "}, \"valorCobrado\": {\"doubleValue\": " + valorExtra + "}, \"isUsoExtraMensalista\": {\"booleanValue\": " + tempIsMensalistaUsoExtra + "}, \"entryPeriod\": {\"integerValue\": \"" + entryPeriod + "\"}, \"observacoes\": {\"stringValue\": \"" + obs + "\"}" + jsonGanchos + "}}";
        
        firebase.registerCheckIn(stayId, json, new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String result) {
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        if (view != null) {
                            String infoVeiculo = (veiculoTipo == 1 ? "da sua moto " : (veiculoTipo == 3 ? "da sua bike " : "do seu carro ")) + "de placa " + placa;
                            view.speak("Beleza. Entrada registrada " + infoVeiculo + ", " + tempPrimeiroNome + ". Boa aula. Já tá tudo liberado pra você.", "ACTION_RESET_SCAN", false);
                            view.resetScanner();
                        }
                    }
                });
            }
            @Override public void onFailure(int code, String error) { handleNetworkError(code, error); }
        });
    }

    private void executarCheckOut() throws Exception {
        JSONObject f = tempActiveStay.getJSONObject("fields");
        final int tipo = Integer.parseInt(f.getJSONObject("veiculoTipo").getString("integerValue"));
        String stayId = tempActiveStay.getString("name").substring(tempActiveStay.getString("name").lastIndexOf("/") + 1);
        final String placa = getJSONString(f, "placa", "");
        
        if (view != null) view.showLoading("Registrando saída...", "Processando...");

        long now = System.currentTimeMillis();
        String json = "{\"fields\": {\"saidaTimestamp\": {\"integerValue\": \"" + now + "\"}, \"timestamp\": {\"integerValue\": \"" + now + "\"}, \"updatedAt\": {\"integerValue\": \"" + now + "\"}, \"status\": {\"integerValue\": \"1\"}, \"isPago\": {\"booleanValue\": true}, \"valorCobrado\": {\"integerValue\": \"0\"}, \"formaPagamento\": {\"integerValue\": \"5\"}}}";
        
        String tempGanchos = "nenhum";
        if (tipo == 1) { 
            if (f.has("capacetes")) {
                JSONArray caps = f.getJSONObject("capacetes").getJSONObject("arrayValue").getJSONArray("values");
                List<String> list = new ArrayList<String>();
                for(int i=0; i<caps.length(); i++) list.add(caps.getJSONObject(i).getString("integerValue"));
                tempGanchos = list.toString().replace("[", "").replace("]", "");
            }
            final String ganchosStr = tempGanchos;
            
            if (view != null) {
                view.showCheckoutDialog(ganchosStr);
                view.speak("Saída confirmada da sua moto de placa " + placa + ", " + tempPrimeiroNome + ". Não esquece de pegar seus capacetes nos ganchos. " + ganchosStr + ". Valeu, e até a próxima.", "ACTION_CHECKOUT_MOTO", false);
            }
        } else {
            if (view != null) {
                view.showCheckoutDialog(null);
                String msg = (tipo == 3 ? "Saída confirmada da sua bike " : "Saída confirmada do seu carro ") + "de placa " + placa + ", " + tempPrimeiroNome + ". Valeu pela preferência, e até a próxima.";
                view.speak(msg, "ACTION_RESET_SCAN", false);
            }
        }

        firebase.patchDocument("patio_diarias", stayId, json, new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String r) { }
            @Override public void onFailure(int code, String error) { }
        });
    }

    @Override
    public void generateNewRegistration(final String placa, final int tipo) {
        if (view != null) view.speak("Beleza. " + (tipo == 1 ? "Sua moto " : "Seu carro ") + "de placa " + placa + " está em análise. Vou ver como tá a situação pra você.", "generic", true);
        firebase.checkPlateStatus(placa, new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String body) {
                if (body.contains("\"document\"")) {
                    if (view != null) view.speak("Opa. Essa placa já tá cadastrada como mensalista. Usa seu código original ou fala com a gente ali no balcão.", "generic", true);
                } else {
                    prosseguirComRegistro(placa, tipo);
                }
            }
            @Override public void onFailure(int code, String error) { prosseguirComRegistro(placa, tipo); }
        });
    }

    private void prosseguirComRegistro(final String placa, final int tipo) {
        final String token = firebase.generateQrToken();
        firebase.registerPending(token, placa, tipo, new FirebaseRestClient.AuthRetryCallback() {
            @Override public void onSuccess(String result) {
                mainHandler.post(new Runnable() {
                    @Override public void run() { 
                        if (view != null) {
                            view.showRegistrationQrCode(token); 
                            view.speak("Prontinho. Código gerado. Agora é só escanear com seu celular e terminar o cadastro na hora que quiser.", "generic", true); 
                        }
                    }
                });
            }
            @Override public void onFailure(int code, String error) { handleNetworkError(code, error); }
        });
    }

    private void handleNetworkError(int code, String error) {
        if (view == null) return;
        if (code == 401) {
            view.speak("Minha sessão expirou e não consegui renovar automaticamente. Por favor, faça o login novamente para me ajudar.", "ACTION_LOGIN_REDIRECT", false);
        } else if (code == -1) {
            view.speak("Estou sem conexão no momento. Por favor, tente novamente. Se continuar assim, vá até o atendimento ali no balcão que eles te ajudam.", "ACTION_RESET_SCAN", false);
        } else {
            view.speak("Ocorreu um erro técnico na comunicação. Tente novamente.", "ACTION_RESET_SCAN", false);
        }
    }

    private boolean bodyContainsEmpty(String body) { return body != null && (body.equals("[]") || body.contains("\"error\"")); }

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
            
            cal.set(Calendar.HOUR_OF_DAY, 23);
            cal.set(Calendar.MINUTE, 59);
            cal.set(Calendar.SECOND, 59);
            cal.set(Calendar.MILLISECOND, 999);
            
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
        try { return fields.getJSONObject(key).optString("stringValue", fallback); } catch (Exception e) {}
        return fallback;
    }
}
