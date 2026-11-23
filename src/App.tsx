import React, { useState } from 'react';
import {
  Folder,
  HardDrive,
  Server,
  Shield,
  Archive,
  FileCode2,
  Columns2,
  Settings,
  CheckCircle2,
  Layers,
  Globe,
  Smartphone,
} from 'lucide-react';

interface ModuleGroup {
  id: string;
  title: string;
  subtitle: string;
  icon: React.ReactNode;
  files: string[];
  highlights: string[];
}

const MODULE_GROUPS: ModuleGroup[] = [
  {
    id: 'build',
    title: 'Gradle, CI/CD & Resources',
    subtitle: 'Part 1 • Compiles cleanly on GitHub Actions',
    icon: <Layers className="w-4 h-4 text-blue-600" />,
    files: [
      '.github/workflows/android.yml',
      'gradle/libs.versions.toml',
      'build.gradle.kts & app/build.gradle.kts',
      'gradlew, gradlew.bat & gradle-wrapper.properties',
      'app/proguard-rules.pro & AndroidManifest.xml',
      'assets/webfs/index.html & res/*',
    ],
    highlights: [
      'AGP 8.5.2 • Kotlin 2.0.20 • Compose BOM 2024.09.03',
      'minSdk 26 / targetSdk 34 / compileSdk 34',
      'Auto keystore signing with debug fallback + v* GitHub Releases',
    ],
  },
  {
    id: 'core',
    title: 'Core Engine, Models & Storage',
    subtitle: 'Part 2 • Scoped Storage, SAF, Recycle Bin & Root',
    icon: <HardDrive className="w-4 h-4 text-indigo-600" />,
    files: [
      'FinderXApp.kt, MainActivity.kt & AppContainer.kt',
      'data/model/* (FileItem, Archive, Network, Settings, Storage, Tools)',
      'data/preferences/SettingsRepository.kt & SecureCredentialStore.kt',
      'data/local/FileSystemRepository.kt & SafFileHelper.kt',
      'data/local/RecycleBinManager.kt, StorageAnalyzer.kt & RootShellHelper.kt',
    ],
    highlights: [
      'Internal storage, SD Card SAF & USB OTG browsing',
      'MD5 / SHA-256 checksums & POSIX permissions',
      'EncryptedSharedPreferences for network credentials',
    ],
  },
  {
    id: 'engines',
    title: 'Archives, Servers, Clients & Services',
    subtitle: 'Part 3 • ZIP/RAR/7z, FTP, WebFS+WebDAV, SMB/SFTP, Vault',
    icon: <Server className="w-4 h-4 text-emerald-600" />,
    files: [
      'data/archive/ArchiveManager.kt (zip4j, junrar, Commons Compress)',
      'data/network/FtpServerEngine.kt & WebFsServerEngine.kt',
      'data/network/RemoteFileClient.kt (FTP/FTPS/SFTP/SMB/WebDAV)',
      'data/tools/FileToolsEngine.kt, ApkManagerEngine.kt & SecureVaultEngine.kt',
      'service/FileOperationService.kt, FtpServerService.kt, FtpQuickSettingsTileService.kt & WebFsServerService.kt',
    ],
    highlights: [
      'Browse inside archives without extracting + AES ZIP encryption',
      'Built-in FTP server + Quick Settings Tile + Wake/Wi-Fi locks',
      'NanoHTTPD WebFS browser UI + WebDAV mount + AES-256-GCM Vault',
    ],
  },
  {
    id: 'ui-core',
    title: 'macOS Theme, Icons, Dual-Pane & Dialogs',
    subtitle: 'Part 4 • Finder Aesthetics & Miller Columns',
    icon: <Columns2 className="w-4 h-4 text-purple-600" />,
    files: [
      'ui/theme/Color.kt, Typography.kt & Theme.kt',
      'ui/icons/FinderIcons.kt (100% original custom Canvas icons)',
      'ui/state/PaneState.kt & MainViewModel.kt',
      'ui/components/FinderSidebar.kt, FinderTopBar.kt & MacTrafficLights.kt',
      'ui/components/FilePaneView.kt, MillerColumnsView.kt & QuickLookDialog.kt',
      'ui/components/PropertiesDialog.kt, FileOperationDialogs.kt & PermissionOnboardingScreen.kt',
    ],
    highlights: [
      'Dual-pane side-by-side (tablet/landscape) & split (portrait) with drag & drop',
      'Icons / List / Miller Columns segmented switcher',
      'Quick Look preview popup & dynamic accent color themes',
    ],
  },
  {
    id: 'viewers-screens',
    title: 'Built-in Viewers, Editors & Feature Screens',
    subtitle: 'Part 5 • Code Editor, Media3, PDF, Hex & Tools',
    icon: <FileCode2 className="w-4 h-4 text-amber-600" />,
    files: [
      'ui/viewers/* (HTML, Syntax Code Editor, Image, Media3, PDF, Markdown, Hex)',
      'ui/screens/MainFinderScreen.kt, StorageAnalyzerScreen.kt & RecycleBinScreen.kt',
      'ui/screens/FtpServerScreen.kt, WebFsServerScreen.kt & NetworkClientScreen.kt',
      'ui/screens/ToolsHubScreen.kt, ApkManagerScreen.kt, SecureVaultScreen.kt & SettingsScreen.kt',
    ],
    highlights: [
      'Syntax highlighting + search/replace + undo/redo + line numbers',
      'Offline HTML viewer (JS toggle + view source) & 16-byte Hex viewer',
      'Zero ads, zero trackers, zero paywalls — 100% unlocked',
    ],
  },
];

export default function App() {
  const [selectedId, setSelectedId] = useState<string>(MODULE_GROUPS[0].id);
  const active = MODULE_GROUPS.find((m) => m.id === selectedId) ?? MODULE_GROUPS[0];

  return (
    <div className="min-h-screen bg-[#ECECEF] p-4 sm:p-8 flex items-center justify-center font-sans text-[#1D1D1F]">
      <div className="w-full max-w-5xl rounded-2xl bg-white/90 backdrop-blur-xl shadow-2xl border border-black/10 overflow-hidden flex flex-col">
        {/* macOS-style Window Top Bar */}
        <div className="h-12 px-4 bg-[#F6F6F8] border-b border-black/10 flex items-center justify-between">
          <div className="flex items-center gap-2">
            <span className="w-3 h-3 rounded-full bg-[#FF5F57] border border-black/10" />
            <span className="w-3 h-3 rounded-full bg-[#FEBC2E] border border-black/10" />
            <span className="w-3 h-3 rounded-full bg-[#28C840] border border-black/10" />
            <div className="ml-3 flex items-center gap-2 text-sm font-semibold text-[#1D1D1F]">
              <Smartphone className="w-4 h-4 text-blue-600" />
              <span>FinderX</span>
              <span className="text-xs font-normal text-neutral-500">com.finderx.app</span>
            </div>
          </div>
          <div className="hidden sm:flex items-center gap-2 text-xs text-neutral-600">
            <span className="px-2 py-0.5 rounded bg-black/5 font-mono">Kotlin 2.0.20</span>
            <span className="px-2 py-0.5 rounded bg-black/5 font-mono">Compose M3</span>
            <span className="px-2 py-0.5 rounded bg-black/5 font-mono">API 26–34</span>
          </div>
        </div>

        {/* Main Split Window */}
        <div className="grid grid-cols-1 md:grid-cols-12 min-h-[540px]">
          {/* Translucent Sidebar */}
          <aside className="md:col-span-4 bg-[#F3F3F6]/90 border-b md:border-b-0 md:border-r border-black/10 p-3 flex flex-col justify-between">
            <div>
              <div className="px-2.5 py-1.5 text-[11px] font-semibold uppercase tracking-wider text-neutral-500">
                Gradle Project Delivery Parts
              </div>
              <nav className="space-y-1 mt-1">
                {MODULE_GROUPS.map((group) => {
                  const isActive = group.id === active.id;
                  return (
                    <button
                      key={group.id}
                      onClick={() => setSelectedId(group.id)}
                      className={`w-full text-left px-3 py-2.5 rounded-lg transition-colors flex items-start gap-2.5 ${
                        isActive
                          ? 'bg-blue-600/12 text-blue-700 font-medium'
                          : 'hover:bg-black/5 text-neutral-700'
                      }`}
                    >
                      <div className="mt-0.5">{group.icon}</div>
                      <div className="min-w-0">
                        <div className="text-sm truncate">{group.title}</div>
                        <div className="text-[11px] text-neutral-500 truncate">{group.subtitle}</div>
                      </div>
                    </button>
                  );
                })}
              </nav>
            </div>

            <div className="mt-6 p-3 rounded-xl bg-white/80 border border-black/5 space-y-2 text-xs text-neutral-600">
              <div className="font-semibold text-neutral-800 flex items-center gap-1.5">
                <Shield className="w-3.5 h-3.5 text-emerald-600" />
                Privacy-First Guarantee
              </div>
              <p className="leading-relaxed">
                Zero ads, zero trackers, zero billing SDKs. Full Android Gradle source code is
                delivered part-by-part in chat — reply <strong>continue</strong> for the next part.
              </p>
            </div>
          </aside>

          {/* Detail Pane */}
          <main className="md:col-span-8 p-6 bg-white flex flex-col justify-between">
            <div>
              <div className="flex items-center gap-2 text-xs font-medium text-blue-600 mb-1">
                <Folder className="w-3.5 h-3.5" />
                <span>{active.subtitle}</span>
              </div>
              <h1 className="text-xl font-semibold tracking-tight text-neutral-900">
                {active.title}
              </h1>

              <div className="mt-5">
                <h2 className="text-xs font-semibold uppercase tracking-wider text-neutral-400 mb-2.5">
                  Included Files & Packages
                </h2>
                <div className="grid grid-cols-1 gap-2">
                  {active.files.map((file) => (
                    <div
                      key={file}
                      className="px-3 py-2 rounded-lg bg-[#F7F7F9] border border-black/5 font-mono text-xs text-neutral-800 flex items-center gap-2"
                    >
                      <Archive className="w-3.5 h-3.5 text-neutral-400 shrink-0" />
                      <span className="truncate">{file}</span>
                    </div>
                  ))}
                </div>
              </div>

              <div className="mt-6">
                <h2 className="text-xs font-semibold uppercase tracking-wider text-neutral-400 mb-2.5">
                  Engineering Highlights
                </h2>
                <ul className="space-y-2">
                  {active.highlights.map((item) => (
                    <li key={item} className="flex items-start gap-2 text-sm text-neutral-700">
                      <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0 mt-0.5" />
                      <span>{item}</span>
                    </li>
                  ))}
                </ul>
              </div>
            </div>

            <div className="mt-8 pt-4 border-t border-black/10 flex flex-wrap items-center justify-between gap-3 text-xs text-neutral-500">
              <div className="flex items-center gap-4">
                <span className="flex items-center gap-1">
                  <Globe className="w-3.5 h-3.5" /> FTP + WebFS + WebDAV + SMB + SFTP
                </span>
                <span className="flex items-center gap-1">
                  <Settings className="w-3.5 h-3.5" /> 73 Production Files
                </span>
              </div>
              <span className="font-mono text-neutral-600">./gradlew assembleDebug assembleRelease</span>
            </div>
          </main>
        </div>
      </div>
    </div>
  );
}
