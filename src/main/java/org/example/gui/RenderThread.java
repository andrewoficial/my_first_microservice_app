package org.example.gui;

import java.time.LocalDateTime;
import javax.swing.*;

import lombok.Getter;
import lombok.Setter;

public class RenderThread implements Runnable {

    private LocalDateTime now = LocalDateTime.now();
    private final Rendeble renderedWindow;

    @Getter @Setter
    private boolean threadLive = true;

    @Getter @Setter
    private long renderDelay = 800L;
    public RenderThread(Rendeble mainWindow) {
        super();
        renderedWindow = mainWindow;
    }

    @Override
    public void run() {
        long millisPrev = System.currentTimeMillis() - renderDelay - renderDelay;
        while ((!Thread.currentThread().isInterrupted()) && threadLive && renderedWindow.isEnable()) {
            if (System.currentTimeMillis() - millisPrev > renderDelay) {
                millisPrev = System.currentTimeMillis();
                renderedWindow.renderData();
            }
            else {
                try {
                    Thread.sleep(renderDelay / 2L);
                    //System.out.println("Sleep " + (Math.min((millisLimit / 3), 300L)) + " time limit is " + millisLimit);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt(); // Восстанавливаем флаг для корректного завершения потока
                }
            }

        }
    }
}
