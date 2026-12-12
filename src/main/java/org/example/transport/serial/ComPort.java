/*
Файл содержит активное соединение по ком-порту

Единый источник списка COM-портов для основного приложения.
Снимок списка обновляется методом updatePorts()/refreshAndGetPorts();
все остальные участники (UI, web-клиент, пул опроса) читают уже
обновлённый снимок через getAllPorts()/getPort(), поэтому индексы
портов везде совпадают.
 */
package org.example.transport.serial;

import java.util.ArrayList;
import java.util.Arrays;

import com.fazecast.jSerialComm.SerialPort;
import lombok.Getter;
import org.example.services.utilites.MyUtilities;
import org.springframework.stereotype.Component;



@Component
public class ComPort {
    public volatile SerialPort activePort;
    private volatile SerialPort[] ports = SerialPort.getCommPorts();

    @Getter
    private volatile int comNumber = 0;



    public void showAllPort() {
        int i = 0;
        for (SerialPort port : ports) {
            System.out.print(i + ". " + port.getDescriptivePortName() + " ");
            System.out.println(port.getPortDescription());
            i++;
        }
    }


    /**
     *Копия текущего снимка списка портов.
     *Снимок обновляется только через {@link #updatePorts()}.
     */
    public ArrayList<SerialPort> getAllPorts() {
        return new ArrayList<>(Arrays.asList(ports));
    }

    /**
     * Порт по индексу в текущем снимке списка или null, если индекса нет.
     */
    public SerialPort getPort(int portIndex) {
        SerialPort[] current = ports;
        if (portIndex < 0 || portIndex >= current.length) {
            return null;
        }
        return current[portIndex];
    }

    /**
     * Индекс порта в текущем снимке списка по системному имени, или -1.
     * Использует тот же снимок, что и {@link #getAllPorts()}, поэтому
     * индекс совпадает с индексом порта в списках UI/web-клиента.
     */
    public int getComNumber(SerialPort portInput) {
        if (portInput == null) return 0;

        SerialPort[] current = ports;
        for (int i = 0; i < current.length; i++) {
            SerialPort port = current[i];
            if (port != null && port.getSystemPortName() != null
                    && port.getSystemPortName().equalsIgnoreCase(portInput.getSystemPortName())) {
                return i;
            }
        }
        return -1;
    }

    public void setPort(int portIndex) {
        SerialPort selected = getPort(portIndex);
        if (selected == null) {
            throw new IndexOutOfBoundsException("COM-порт с индексом " + portIndex + " отсутствует");
        }
        activePort = selected;
        comNumber = portIndex;
    }

    /**
     * Перечитывает список портов из ОС. Старый массив не изменяется,
     * поэтому параллельные читатели не увидят обнулённые элементы.
     */
    public synchronized void updatePorts() {
        ports = SerialPort.getCommPorts();
    }

    /**
     * Обновляет снимок и возвращает его копию. Вызывается при построении
     * списка портов в UI, чтобы все дальнейшие обращения по индексу
     * работали с тем же порядком портов.
     */
    public ArrayList<SerialPort> refreshAndGetPorts() {
        updatePorts();
        return getAllPorts();
    }

    public String getCurrentComName() {
        return MyUtilities.removeComWord(activePort.getSystemPortName());
    }

}
