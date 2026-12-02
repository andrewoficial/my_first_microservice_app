#define MyAppName "Elephant Monitor"
#define MyAppVersion "2.0.0"
#define MyAppPublisher "Andrew Official"
#define MyAppURL "https://github.com/andrewoficial/my_first_microservice_app/"

[Setup]
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppPublisher={#MyAppPublisher}
AppPublisherURL={#MyAppURL}
AppSupportURL={#MyAppURL}
AppUpdatesURL={#MyAppURL}
DefaultDirName=C:\ElephantMonitor
OutputDir=output
OutputBaseFilename=ElephantMonitor_Setup
Compression=lzma
SolidCompression=yes
SetupIconFile=..\src\main\resources\static\favicon.ico
ArchitecturesAllowed=x64
ArchitecturesInstallIn64BitMode=x64
SetupLogging=yes

[Files]
Source: "..\src\main\resources\static\favicon.ico"; DestDir: "{app}"; Flags: ignoreversion
Source: "sources\launcher.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "sources\OpenJDK21U-jdk_x64_windows_hotspot_21.0.8_9.msi"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\target\Elephant-Monitor-2.0.0.jar"; DestDir: "{app}"; Flags: ignoreversion

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked

[Icons]
Name: "{autoprograms}\{#MyAppName}"; Filename: "{app}\launcher.exe"; WorkingDir: "{app}"; IconFilename: "{app}\favicon.ico"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\launcher.exe"; WorkingDir: "{app}"; IconFilename: "{app}\favicon.ico"; Tasks: desktopicon

[Run]
Filename: "https://github.com/andrewoficial/my_first_microservice_app/blob/master/README.md"; Description: "View documentation"; Flags: postinstall shellexec unchecked

[UninstallDelete]
Type: filesandordirs; Name: "{app}"
