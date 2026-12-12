package org.example.transport.ble;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Ручной smoke нативного BLE-стека: загрузка DLL ble-core, опрос адаптеров,
 * короткий скан. Запускается ТОЛЬКО по явному флагу
 * ({@code mvn test -Dtest=BleStackSmokeTest -Dble.smoke=true}), потому что
 * требует Windows с Bluetooth-радио — в CI на ubuntu ядро не загрузится.
 */
@EnabledIfSystemProperty(named = "ble.smoke", matches = "true")
public class BleStackSmokeTest {
    private static final int SCAN_MS = 3000;
    private static final int WAIT_MS = 3600;

    @Test
    public void nativeCoreLoadsAndScans() throws Exception {
        BleTransportService service = new BleTransportService();

        String version = service.version();
        assertNotNull(version);
        assertTrue(version.contains("blecore"),
                "версия ядра должна содержать 'blecore', было: " + version);
        assertFalse(service.getLoadFailure() != null, "loadFailure: " + service.getLoadFailure());
        System.out.println("BLE smoke: ядро = " + version);

        System.out.println("BLE smoke: адаптеры = " + service.adapters());

        service.startDeviceScan(SCAN_MS, device ->
                        System.out.println("BLE smoke: найдено " + device),
                () -> System.out.println("BLE smoke: скан завершён"));
        Thread.sleep(WAIT_MS);
        service.stopScan();

        System.out.println("BLE smoke: устройств в последнем скане = " + service.lastResults().size());
        assertTrue(service.lastResults().size() >= 0);
    }
}
