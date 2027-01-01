package br.com.lume;

import br.com.lume.ITranscript;

interface ISpeechDecoder {
    void prepare();
    String transcribe(in byte[] clip);
    ITranscript openTranscript();
}
