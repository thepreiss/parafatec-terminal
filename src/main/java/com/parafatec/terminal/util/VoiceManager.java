package com.parafatec.terminal.util;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.HashMap;
import java.util.Locale;
import android.os.Build;
import android.speech.tts.Voice;
import android.util.Log;

@SuppressWarnings("deprecation")
public class VoiceManager implements TextToSpeech.OnInitListener {
    
    public interface VoiceCallback {
        void onSpeechDone(String utteranceId);
    }

    private static VoiceManager instance;
    private TextToSpeech tts;
    private boolean isInitialized = false;
    private java.util.List<SpeechItem> queue = new java.util.ArrayList<SpeechItem>();
    private ToneGenerator toneGen;
    private VoiceCallback currentCallback;

    private static class SpeechItem {
        String text;
        String id;
        boolean flush;
        SpeechItem(String t, String i, boolean f) { text = t; id = i; flush = f; }
    }

    public static synchronized VoiceManager getInstance(Context context) {
        if (instance == null) {
            instance = new VoiceManager(context.getApplicationContext());
        }
        return instance;
    }

    private VoiceManager(final Context context) {
        try {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            int maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, (int)(maxVol * 0.8), 0);
        } catch (Exception e) {}

        // Tenta usar o motor padrão do sistema (que costuma ser o Google TTS se disponível)
        // para um tom mais natural.
        tts = new TextToSpeech(context, this);
        
        try {
            toneGen = new ToneGenerator(AudioManager.STREAM_MUSIC, 100);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void setCallback(VoiceCallback callback) {
        this.currentCallback = callback;
    }

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            // 1. Cadeia de Idiomas (Fallback)
            Locale[] priority = {
                new Locale("pt", "BR"),
                new Locale("pt", "PT"),
                Locale.US
            };
            
            for (Locale loc : priority) {
                int res = tts.setLanguage(loc);
                if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.i("VoiceManager", "Idioma definido: " + loc.getDisplayName());
                    break;
                }
            }

            // 2. Seleção de Voz Masculina (API 21+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                try {
                    java.util.Set<Voice> voices = tts.getVoices();
                    if (voices != null) {
                        for (Voice v : voices) {
                            String name = v.getName().toLowerCase();
                            // Busca por vozes masculinas no idioma atual
                            if ((name.contains("male") || name.contains("masculino")) && 
                                 v.getLocale().getLanguage().equals(tts.getLanguage().getLanguage())) {
                                tts.setVoice(v);
                                Log.i("VoiceManager", "Voz masculina selecionada: " + v.getName());
                                break;
                            }
                        }
                    }
                } catch (Exception e) {
                    Log.e("VoiceManager", "Erro ao selecionar voz específica", e);
                }
            }

            // 3. Ajustes de Fluidez (Perfil Masculino Natural)
            tts.setSpeechRate(1.05f); // Velocidade otimizada para terminais
            tts.setPitch(0.9f);       // Tom levemente mais grave para naturalidade masculina
            
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) {}
                @Override public void onDone(String utteranceId) { if (currentCallback != null) currentCallback.onSpeechDone(utteranceId); }
                @Override public void onError(String utteranceId) { if (currentCallback != null) currentCallback.onSpeechDone(utteranceId); }
            });

            isInitialized = true;
            for (SpeechItem item : queue) speak(item.text, item.id, item.flush);
            queue.clear();
        }
    }

    public void speak(String text) {
        speak(text, "generic", true);
    }

    public void speak(String text, String utteranceId, boolean flush) {
        if (text == null || text.isEmpty()) return;
        
        if (!isInitialized) {
            queue.add(new SpeechItem(text, utteranceId, flush));
            return;
        }

        HashMap<String, String> params = new HashMap<String, String>();
        params.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId);
        
        // Se a frase contiver pontuação forte, adicionar silêncio antes/depois
        if (text.contains(".") || text.contains("!") || text.contains("?")) {
            tts.speak(text, flush ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, params);
            tts.playSilence(500, TextToSpeech.QUEUE_ADD, null); // Pausinha de meio segundo
        } else {
            tts.speak(text, flush ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, params);
        }

        String lower = text.toLowerCase();
        if (lower.contains("sucesso") || lower.contains("confirmada") || lower.contains("bem-vindo")) beepSuccess();
        else if (lower.contains("erro") || lower.contains("inválido") || lower.contains("ops")) beepError();
    }

    public void beepSuccess() { if (toneGen != null) toneGen.startTone(ToneGenerator.TONE_PROP_ACK, 200); }
    public void beepError() { if (toneGen != null) toneGen.startTone(ToneGenerator.TONE_PROP_NACK, 500); }
    public void stop() { if (tts != null) tts.stop(); }
}
