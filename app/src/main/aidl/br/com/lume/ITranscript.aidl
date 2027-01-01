package br.com.lume;

interface ITranscript {
    String accept(in byte[] block, boolean progress);
    String finalResult();
    void close();
}
