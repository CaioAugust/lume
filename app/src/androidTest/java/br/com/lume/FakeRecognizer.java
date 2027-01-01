package br.com.lume;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.provider.Settings;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;
import java.util.Collections;

/** Answers what the test asked for in a system setting. In Java: it runs in the test package's own process, without the Kotlin library. */
public class FakeRecognizer extends RecognitionService {
    private interface Step { void run() throws RemoteException; }
    private final Handler handler = new Handler(Looper.getMainLooper());

    private void after(long ms, Step step) {
        handler.postDelayed(() -> { try { step.run(); } catch (RemoteException ignored) { } }, ms);
    }

    private static Bundle words(String text) {
        Bundle bundle = new Bundle();
        bundle.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, new ArrayList<>(Collections.singletonList(text)));
        return bundle;
    }

    @Override protected void onStartListening(Intent intent, Callback listener) {
        String mode = Settings.Global.getString(getContentResolver(), "lume_fake_speech");
        if ("fail".equals(mode)) { after(0, () -> listener.error(SpeechRecognizer.ERROR_NETWORK)); return; }
        after(0, () -> listener.readyForSpeech(new Bundle()));
        if ("quiet".equals(mode)) { after(600, () -> listener.error(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)); return; }
        after(100, listener::beginningOfSpeech);
        after(300, () -> listener.partialResults(words("que horas")));
        after(900, () -> { listener.endOfSpeech(); listener.results(words("que horas são agora")); });
    }

    @Override protected void onCancel(Callback listener) { handler.removeCallbacksAndMessages(null); }
    @Override protected void onStopListening(Callback listener) { }
}
