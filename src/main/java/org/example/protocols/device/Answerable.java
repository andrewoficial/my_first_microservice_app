package org.example.protocols.device;

public interface Answerable {

    byte[] generateAnswer(byte[] message);
}
