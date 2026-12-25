# ============================================================
# Фейковый прибор FVD-1 для проверки слона через com0com.
# Запуск:  powershell -ExecutionPolicy Bypass -File scripts\fvd1-fake-device.ps1 -Port COM40
# Слон:    тот же порт пары на другом конце (COM41), 9600 8N1, CRLF.
# Останавливать: Ctrl+C
# ============================================================
param(
    [string]$Port = "COM40",
    [int]$Baud = 9600
)

$ErrorActionPreference = "Stop"
$state = @{
    "UH" = 5000   # амплитуда, В
    "UL" = 2500   # напряжение удержания, В
    "TH" = 100    # длительность импульса, мкс
    "TL" = 50     # длительность удержания, мкс
    "TP" = 1000   # период, мс
}

Write-Host "=== FVD-1 fake device on $Port ($Baud 8N1, CRLF) ===" -ForegroundColor Cyan
Write-Host "Ожидает команды слона. Ctrl+C — выход.`n"

$serial = New-Object System.IO.Ports.SerialPort
$serial.PortName = $Port
$serial.BaudRate = $Baud
$serial.DataBits = 8
$serial.Parity   = [System.IO.Ports.Parity]::None
$serial.StopBits = [System.IO.Ports.StopBits]::One
$serial.NewLine  = "`r`n"
$serial.ReadTimeout = 200
$serial.Open()

function Log($dir, $text) {
    $ts = Get-Date -Format "HH:mm:ss.fff"
    Write-Host "[$ts] $dir $text"
}

try {
    while ($true) {
        try {
            $line = $serial.ReadLine()
        } catch [TimeoutException] {
            continue
        }
        $line = $line.Trim()
        if ($line.Length -eq 0) { continue }
        Log "RX" $line
        $parts = $line -split ' ', 2
        $cmd = $parts[0]
        $arg = if ($parts.Count -gt 1) { $parts[1] } else { $null }

        switch -Regex ($cmd) {
            '^@RDMD$' { $resp = "@RAMD Manual" }
            '^@RDUH$' { $resp = "@RAUH $($state['UH'])" }
            '^@RDUL$' { $resp = "@RAUL $($state['UL'])" }
            '^@RDTH$' { $resp = "@RATH $($state['TH'])" }
            '^@RDTL$' { $resp = "@RATH $($state['TL'])" }   # опечатка документа
            '^@WRUH$' { $state['UH'] = [int]$arg; $resp = "@WRUH OK" }
            '^@WRUL$' { $state['UL'] = [int]$arg; $resp = "@WRUL OK" }
            '^@WRTH$' { $state['TH'] = [int]$arg; $resp = "@WRTH OK" }
            '^@WRTL$' { $state['TL'] = [int]$arg; $resp = "@WRTL OK" }
            '^@WRTP$' { $state['TP'] = [int]$arg; $resp = "@WRTP OK" }
            '^@ST1P$' { $resp = "@ST1P OK"; Log "--" "одиночный импульс" }
            '^@STNP$' { $resp = "@STNP OK"; Log "--" "пуск последовательности" }
            '^@STOP$' { $resp = "@STOP OK"; Log "--" "останов генерации" }
            default   { Log "--" "НЕИЗВЕСТНАЯ команда: $line"; $resp = $null }
        }

        if ($resp) {
            $serial.WriteLine($resp)
            Log "TX" $resp
        }
    }
}
finally {
    $serial.Close()
    Write-Host "`n=== Прибор остановлен ===" -ForegroundColor Cyan
}
