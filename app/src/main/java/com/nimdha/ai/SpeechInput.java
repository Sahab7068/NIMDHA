package com.nimdha.ai;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;

/** Speech-to-Text wrapper around Android SpeechRecognizer. Call from the main thread. */
public class SpeechInput {
    public interface Listener {
        void onPartial(String text);
        void onFinal(String text);
        void onError(String message, boolean noMatch);
        void onLevel(float level);
    }

    private final Context ctx;
    private SpeechRecognizer recognizer;
    private boolean listening = false;

    public SpeechInput(Context context) {
        ctx = context.getApplicationContext();
    }

    public boolean available() {
        return SpeechRecognizer.isRecognitionAvailable(ctx);
    }

    public void start(String lang, final Listener l) {
        destroy();
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(ctx);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) { listening = true; }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float rmsdB) {
                    l.onLevel(Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f)));
                }
                @Override public void onBufferReceived(byte[] buffer) { }
                @Override public void onEndOfSpeech() { listening = false; }
                @Override public void onError(int error) {
                    listening = false;
                    switch (error) {
                        case SpeechRecognizer.ERROR_NO_MATCH:
                        case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                            l.onError("Kuch sunai nahi diya. Dobara try karein.", true);
                            break;
                        case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                            l.onError("Microphone permission chahiye.", false);
                            break;
                        case SpeechRecognizer.ERROR_NETWORK:
                        case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                            l.onError("Voice recognition ke liye internet check karein.", false);
                            break;
                        case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                            l.onError("Mic abhi busy hai, ek second baad try karein.", false);
                            break;
                        case SpeechRecognizer.ERROR_AUDIO:
                            l.onError("Audio record karne mein dikkat aayi.", false);
                            break;
                        case SpeechRecognizer.ERROR_CLIENT:
                            break;
                        default:
                            l.onError("Voice recognition error (" + error + ").", false);
                    }
                }
                @Override public void onResults(Bundle results) {
                    listening = false;
                    ArrayList<String> r = results != null
                            ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                    if (r != null && !r.isEmpty()) l.onFinal(r.get(0));
                    else l.onError("Kuch sunai nahi diya. Dobara try karein.", true);
                }
                @Override public void onPartialResults(Bundle partial) {
                    ArrayList<String> r = partial != null
                            ? partial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                    if (r != null && !r.isEmpty()) l.onPartial(r.get(0));
                }
                @Override public void onEvent(int eventType, Bundle params) { }
            });
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            recognizer.startListening(i);
            listening = true;
        } catch (Exception e) {
            listening = false;
            l.onError("Voice recognition start nahi ho paaya.", false);
        }
    }

    public void stop() {
        if (recognizer != null && listening) {
            try {
                recognizer.stopListening();
            } catch (Exception ignored) {
            }
            listening = false;
        }
    }

    public void destroy() {
        listening = false;
        if (recognizer != null) {
            try {
                recognizer.destroy();
            } catch (Exception ignored) {
            }
            recognizer = null;
        }
    }
}
