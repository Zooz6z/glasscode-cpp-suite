; GlassCode C++ Studio — Inno Setup 6 Windows x64 Installer
#define MyAppName "GlassCode C++ Studio"
#define MyAppVersion "2.1.0"
#define MyAppPublisher "Eng. Zeyad Saber"
#define MyAppURL "https://github.com/ZeyadSaberDev"

[Setup]
AppId={{8E9A3F42-5C6D-4B21-9A77-2D9E1C4A7F20}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppPublisher={#MyAppPublisher}
AppPublisherURL={#MyAppURL}
DefaultDirName={autopf}\GlassCodeCPP
DefaultGroupName={#MyAppName}
ArchitecturesInstallIn64BitMode=x64compatible
SetupIconFile=..\assets\glasscode.ico
UninstallDisplayIcon={app}\GlassCode.exe
OutputDir=..\release
OutputBaseFilename=GlassCode-CPP-Setup-x64
Compression=lzma2/fast
SolidCompression=yes
WizardStyle=modern
PrivilegesRequired=lowest

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "Create a &Desktop shortcut"; GroupDescription: "Additional shortcuts:"
Name: "contextmenu"; Description: "Add 'Open with GlassCode C++' to Windows Explorer context menu"; GroupDescription: "Windows Integration:"

[Files]
Source: "..\dist\GlassCode-CPP\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\{#MyAppName}"; Filename: "{app}\GlassCode.exe"; IconFilename: "{app}\GlassCode.exe"; WorkingDir: "{app}"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\GlassCode.exe"; IconFilename: "{app}\GlassCode.exe"; WorkingDir: "{app}"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Classes\Directory\shell\GlassCodeCPP"; ValueType: string; ValueData: "Open with GlassCode C++"; Tasks: contextmenu; Flags: uninsdeletekey
Root: HKCU; Subkey: "Software\Classes\Directory\shell\GlassCodeCPP"; ValueType: string; ValueName: "Icon"; ValueData: """{app}\GlassCode.exe"""; Tasks: contextmenu
Root: HKCU; Subkey: "Software\Classes\Directory\shell\GlassCodeCPP\command"; ValueType: string; ValueData: """{app}\GlassCode.exe"" ""%V"""; Tasks: contextmenu
Root: HKCU; Subkey: "Software\Classes\*\shell\GlassCodeCPP"; ValueType: string; ValueData: "Open with GlassCode C++"; Tasks: contextmenu; Flags: uninsdeletekey
Root: HKCU; Subkey: "Software\Classes\*\shell\GlassCodeCPP"; ValueType: string; ValueName: "Icon"; ValueData: """{app}\GlassCode.exe"""; Tasks: contextmenu
Root: HKCU; Subkey: "Software\Classes\*\shell\GlassCodeCPP\command"; ValueType: string; ValueData: """{app}\GlassCode.exe"" ""%1"""; Tasks: contextmenu

[Run]
Filename: "{app}\GlassCode.exe"; Description: "Launch GlassCode C++ Studio"; Flags: nowait postinstall skipifsilent
