import React, { useMemo, useState } from 'react';
import {
  Check,
  CheckCircle2,
  Columns2,
  Copy,
  Download,
  FileCode2,
  Folder,
  GitBranch,
  HardDrive,
  KeyRound,
  Layers,
  Play,
  Search,
  Server,
  Shield,
  Smartphone,
  Terminal,
} from 'lucide-react';

type NavTab = 'github' | 'explorer' | 'workflow';

interface FileGroup {
  id: string;
  title: string;
  badge: string;
  icon: React.ReactNode;
  files: string[];
}

const PROJECT_FILE_GROUPS: FileGroup[] = [
  {
    id: 'build',
    title: 'Gradle, Wrapper & GitHub Actions CI',
    badge: '10 files',
    icon: <Layers className="w-4 h-4 text-[#007AFF]" />,
    files: [
      '.github/workflows/android.yml',
      '.gitignore',
      'README.md',
      'build.gradle.kts',
      'settings.gradle.kts',
      'gradle.properties',
      'gradlew',
      'gradlew.bat',
      'gradle/libs.versions.toml',
      'gradle/wrapper/gradle-wrapper.properties',
    ],
  },
  {
    id: 'app-config',
    title: 'App Config, Manifest, WebFS UI & Resources',
    badge: '27 files',
    icon: <Smartphone className="w-4 h-4 text-[#5856D6]" />,
    files: [
      'app/build.gradle.kts',
      'app/proguard-rules.pro',
      'app/src/main/AndroidManifest.xml',
      'app/src/main/assets/webfs/index.html',
      'app/src/main/res/drawable/app_icon.png',
      'app/src/main/res/drawable/ic_launcher_background.xml',
      'app/src/main/res/drawable/ic_launcher_foreground.png',
      'app/src/main/res/drawable/ic_qs_ftp.xml',
      'app/src/main/res/drawable/tv_banner.png',
      'app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml',
      'app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml',
      'app/src/main/res/mipmap-mdpi/ic_launcher.png',
      'app/src/main/res/mipmap-mdpi/ic_launcher_round.png',
      'app/src/main/res/mipmap-hdpi/ic_launcher.png',
      'app/src/main/res/mipmap-hdpi/ic_launcher_round.png',
      'app/src/main/res/mipmap-xhdpi/ic_launcher.png',
      'app/src/main/res/mipmap-xhdpi/ic_launcher_round.png',
      'app/src/main/res/mipmap-xxhdpi/ic_launcher.png',
      'app/src/main/res/mipmap-xxhdpi/ic_launcher_round.png',
      'app/src/main/res/mipmap-xxxhdpi/ic_launcher.png',
      'app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png',
      'app/src/main/res/values/colors.xml',
      'app/src/main/res/values/strings.xml',
      'app/src/main/res/values/themes.xml',
      'app/src/main/res/xml/backup_rules.xml',
      'app/src/main/res/xml/data_extraction_rules.xml',
      'app/src/main/res/xml/file_paths.xml',
    ],
  },
  {
    id: 'core-data',
    title: 'Core App, Models, Storage, Shizuku & Preferences',
    badge: '25 files',
    icon: <HardDrive className="w-4 h-4 text-[#34C759]" />,
    files: [
      'app/src/main/aidl/com/finderx/app/data/local/IShizukuFileService.aidl',
      'app/src/main/java/com/finderx/app/FinderXApp.kt',
      'app/src/main/java/com/finderx/app/MainActivity.kt',
      'app/src/main/java/com/finderx/app/di/AppContainer.kt',
      'app/src/main/java/com/finderx/app/data/model/ArchiveEntryItem.kt',
      'app/src/main/java/com/finderx/app/data/model/CloudModels.kt',
      'app/src/main/java/com/finderx/app/data/model/FileItem.kt',
      'app/src/main/java/com/finderx/app/data/model/NetworkModels.kt',
      'app/src/main/java/com/finderx/app/data/model/SettingsModels.kt',
      'app/src/main/java/com/finderx/app/data/model/StorageModels.kt',
      'app/src/main/java/com/finderx/app/data/model/ToolModels.kt',
      'app/src/test/java/com/finderx/app/data/model/DownloadGroupTest.kt',
      'app/src/main/java/com/finderx/app/data/preferences/SecureCredentialStore.kt',
      'app/src/main/java/com/finderx/app/data/preferences/SettingsRepository.kt',
      'app/src/main/java/com/finderx/app/data/local/FileSystemCore.kt',
      'app/src/main/java/com/finderx/app/data/local/FileSystemRepository.kt',
      'app/src/main/java/com/finderx/app/data/local/RecycleBinManager.kt',
      'app/src/main/java/com/finderx/app/data/local/RootShellHelper.kt',
      'app/src/main/java/com/finderx/app/data/local/SafFileHelper.kt',
      'app/src/main/java/com/finderx/app/data/local/ShizukuFileHelper.kt',
      'app/src/main/java/com/finderx/app/data/local/ShizukuFileUserService.kt',
      'app/src/main/java/com/finderx/app/data/local/StorageAnalyzer.kt',
      'app/src/main/java/com/finderx/app/data/local/UndoManager.kt',
      'app/src/test/java/com/finderx/app/data/local/FileSystemRepositoryTest.kt',
      'app/src/test/java/com/finderx/app/data/local/UndoManagerTest.kt',
    ],
  },
  {
    id: 'engines-services',
    title: 'Archives, Cloud, Wi-Fi Share, Network Servers & Services',
    badge: '43 files',
    icon: <Server className="w-4 h-4 text-[#FF9500]" />,
    files: [
      'app/src/main/java/com/finderx/app/data/archive/ArchiveManager.kt',
      'app/src/test/java/com/finderx/app/data/archive/ArchiveManagerTest.kt',
      'app/src/main/java/com/finderx/app/data/cloud/CloudManager.kt',
      'app/src/main/java/com/finderx/app/data/cloud/CloudOAuthHelper.kt',
      'app/src/main/java/com/finderx/app/data/cloud/CloudProvider.kt',
      'app/src/main/java/com/finderx/app/data/cloud/DropboxProvider.kt',
      'app/src/main/java/com/finderx/app/data/cloud/GoogleDriveProvider.kt',
      'app/src/main/java/com/finderx/app/data/cloud/OneDriveProvider.kt',
      'app/src/test/java/com/finderx/app/data/cloud/CloudOAuthHelperTest.kt',
      'app/src/main/java/com/finderx/app/data/network/FtpProtocol.kt',
      'app/src/main/java/com/finderx/app/data/network/FtpServerEngine.kt',
      'app/src/main/java/com/finderx/app/data/network/FtpTlsCertificateManager.kt',
      'app/src/main/java/com/finderx/app/data/network/PairingAuthCrypto.kt',
      'app/src/main/java/com/finderx/app/data/network/RemoteFileClient.kt',
      'app/src/main/java/com/finderx/app/data/network/ServerUrlParser.kt',
      'app/src/test/java/com/finderx/app/data/network/ServerUrlParserTest.kt',
      'app/src/main/java/com/finderx/app/data/network/WebFsServerEngine.kt',
      'app/src/main/java/com/finderx/app/data/network/WifiShareEngine.kt',
      'app/src/test/java/com/finderx/app/data/network/FtpProtocolTest.kt',
      'app/src/test/java/com/finderx/app/data/network/PairingAuthCryptoTest.kt',
      'app/src/main/java/com/finderx/app/data/tools/ApkManagerEngine.kt',
      'app/src/main/java/com/finderx/app/data/tools/ApkSafetyInspector.kt',
      'app/src/main/java/com/finderx/app/data/tools/ApkSafetyValidator.kt',
      'app/src/test/java/com/finderx/app/data/tools/ApkSafetyValidatorTest.kt',
      'app/src/main/java/com/finderx/app/data/tools/CommandRegistry.kt',
      'app/src/test/java/com/finderx/app/data/tools/CommandPaletteTest.kt',
      'app/src/main/java/com/finderx/app/data/tools/DownloadGrouper.kt',
      'app/src/main/java/com/finderx/app/data/tools/DownloadOrganizer.kt',
      'app/src/test/java/com/finderx/app/data/tools/DownloadOrganizerTest.kt',
      'app/src/main/java/com/finderx/app/data/tools/FileToolsEngine.kt',
      'app/src/main/java/com/finderx/app/data/tools/FolderOrganizer.kt',
      'app/src/test/java/com/finderx/app/data/tools/FolderOrganizerTest.kt',
      'app/src/main/java/com/finderx/app/data/tools/FolderPickerLogic.kt',
      'app/src/test/java/com/finderx/app/data/tools/FolderPickerLogicTest.kt',
      'app/src/main/java/com/finderx/app/data/tools/FuzzyMatcher.kt',
      'app/src/main/java/com/finderx/app/data/tools/SecureVaultEngine.kt',
      'app/src/main/java/com/finderx/app/data/tools/StorageMapEngine.kt',
      'app/src/test/java/com/finderx/app/data/tools/StorageMapEngineTest.kt',
      'app/src/main/java/com/finderx/app/service/ApkInstallResultReceiver.kt',
      'app/src/main/java/com/finderx/app/service/FileOperationService.kt',
      'app/src/main/java/com/finderx/app/service/FtpQuickSettingsTileService.kt',
      'app/src/main/java/com/finderx/app/service/FtpServerService.kt',
      'app/src/main/java/com/finderx/app/service/WebFsServerService.kt',
    ],
  },
  {
    id: 'ui-core',
    title: 'macOS Theme, Custom Icons, State & Components',
    badge: '23 files',
    icon: <Columns2 className="w-4 h-4 text-[#AF52DE]" />,
    files: [
      'app/src/main/java/com/finderx/app/ui/theme/Color.kt',
      'app/src/main/java/com/finderx/app/ui/theme/Theme.kt',
      'app/src/main/java/com/finderx/app/ui/theme/Typography.kt',
      'app/src/main/java/com/finderx/app/ui/tv/TvSupport.kt',
      'app/src/main/java/com/finderx/app/ui/icons/FinderIcons.kt',
      'app/src/main/java/com/finderx/app/ui/state/MainViewModel.kt',
      'app/src/main/java/com/finderx/app/ui/state/PaneState.kt',
      'app/src/test/java/com/finderx/app/ui/state/PaneSelectionTest.kt',
      'app/src/main/java/com/finderx/app/ui/components/ApkInstallReviewDialog.kt',
      'app/src/main/java/com/finderx/app/ui/components/CommandPaletteDialog.kt',
      'app/src/main/java/com/finderx/app/ui/components/FileOperationDialogs.kt',
      'app/src/main/java/com/finderx/app/ui/components/FilePaneView.kt',
      'app/src/main/java/com/finderx/app/ui/components/FinderSidebar.kt',
      'app/src/main/java/com/finderx/app/ui/components/FinderTopBar.kt',
      'app/src/main/java/com/finderx/app/ui/components/FolderPickerDialog.kt',
      'app/src/main/java/com/finderx/app/ui/components/MacTrafficLights.kt',
      'app/src/main/java/com/finderx/app/ui/components/OrganizeFolderDialogs.kt',
      'app/src/main/java/com/finderx/app/ui/components/PermissionOnboardingScreen.kt',
      'app/src/main/java/com/finderx/app/ui/components/PropertiesDialog.kt',
      'app/src/main/java/com/finderx/app/ui/components/QrScanner.kt',
      'app/src/main/java/com/finderx/app/ui/components/QuickLookDialog.kt',
      'app/src/main/java/com/finderx/app/ui/components/MillerColumnsView.kt',
      'app/src/main/java/com/finderx/app/ui/components/SpeedDialFab.kt',
    ],
  },
  {
    id: 'viewers-screens',
    title: 'Built-in Viewers, Virtualized Editor & Feature Screens',
    badge: '27 files',
    icon: <FileCode2 className="w-4 h-4 text-[#FF2D55]" />,
    files: [
      'app/src/main/java/com/finderx/app/data/editor/ChunkedTextFileReader.kt',
      'app/src/main/java/com/finderx/app/data/editor/CodeSyntaxHighlighter.kt',
      'app/src/test/java/com/finderx/app/data/editor/ChunkedTextFileReaderTest.kt',
      'app/src/test/java/com/finderx/app/data/editor/CodeSyntaxHighlighterTest.kt',
      'app/src/main/java/com/finderx/app/ui/viewers/BuiltInViewerPolicy.kt',
      'app/src/test/java/com/finderx/app/ui/viewers/BuiltInViewerPolicyTest.kt',
      'app/src/main/java/com/finderx/app/ui/viewers/CodeTextEditorScreen.kt',
      'app/src/main/java/com/finderx/app/ui/viewers/HexViewerScreen.kt',
      'app/src/main/java/com/finderx/app/ui/viewers/HtmlViewerScreen.kt',
      'app/src/main/java/com/finderx/app/ui/viewers/ImageViewerScreen.kt',
      'app/src/main/java/com/finderx/app/ui/viewers/MarkdownPreviewScreen.kt',
      'app/src/main/java/com/finderx/app/ui/viewers/MediaPlayerScreen.kt',
      'app/src/main/java/com/finderx/app/ui/viewers/PdfViewerScreen.kt',
      'app/src/main/java/com/finderx/app/ui/viewers/ViewerRouterScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/ApkManagerScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/DownloadsByTypeScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/FtpServerScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/MainFinderScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/NetworkClientScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/RecycleBinScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/SecureVaultScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/SettingsScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/StorageAnalyzerScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/ToolsHubScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/TvHomeScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/WebFsServerScreen.kt',
      'app/src/main/java/com/finderx/app/ui/screens/WifiShareScreen.kt',
    ],
  },
];

const WORKFLOW_STEPS = [
  { step: '01', name: 'Checkout repository', detail: 'actions/checkout@v5 (Node 24)' },
  { step: '02', name: 'Set up JDK 17 (Temurin)', detail: 'actions/setup-java@v5 • java-version: 17' },
  { step: '03', name: 'Set up Gradle 8.7', detail: 'gradle/actions/setup-gradle@v5 (cached)' },
  { step: '04', name: 'Bootstrap Gradle wrapper jar', detail: 'Auto-generates gradle-wrapper.jar if absent + chmod +x gradlew' },
  { step: '05', name: 'Run JUnit 4 Unit Tests (JVM)', detail: './gradlew testDebugUnitTest --console=plain (18 pure-JVM suites)' },
  { step: '06', name: 'Publish Test Summary & Reports', detail: 'JUnit XML summary in Job Summary + FinderX-Unit-Test-Reports artifact' },
  { step: '07', name: 'Decode Release Keystore', detail: 'Uses KEYSTORE_BASE64 secrets or safely falls back to debug signing' },
  { step: '08', name: 'Assemble Debug & Release APKs', detail: './gradlew assembleDebug & assembleRelease (R8 + ProGuard hardened)' },
  { step: '09', name: 'Upload APK Artifacts', detail: 'actions/upload-artifact@v6 • FinderX-debug.apk & FinderX-release.apk' },
];

const PUSH_COMMANDS = `unzip FinderX-GitHub-Project.zip -d FinderX
cd FinderX
git init -b main
git add .
git commit -m "Initial FinderX Android app with GitHub Actions CI"
git remote add origin https://github.com/YOUR_USERNAME/FinderX.git
git push -u origin main`;

const KEYSTORE_COMMANDS = `keytool -genkeypair -v -keystore finderx-release.keystore \\
  -alias finderx -keyalg RSA -keysize 2048 -validity 10000

base64 -w 0 finderx-release.keystore > keystore.b64`;

const RELEASE_TAG_COMMANDS = `git tag v1.0.0
git push origin v1.0.0`;

function CodeSnippet({ id, code, copiedId, onCopy }: { id: string; code: string; copiedId: string | null; onCopy: (id: string, text: string) => void }) {
  const isCopied = copiedId === id;
  return (
    <div className="relative rounded-xl bg-[#18181B] text-[#F4F4F5] border border-black/15 overflow-hidden">
      <button
        onClick={() => onCopy(id, code)}
        className="absolute top-2.5 right-2.5 inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-white/10 hover:bg-white/20 text-[11px] font-medium text-white transition-colors"
      >
        {isCopied ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
        <span>{isCopied ? 'Copied' : 'Copy'}</span>
      </button>
      <pre className="p-3.5 pr-20 text-xs font-mono leading-relaxed overflow-x-auto">{code}</pre>
    </div>
  );
}

export default function App() {
  const [activeTab, setActiveTab] = useState<NavTab>('github');
  const [selectedGroupId, setSelectedGroupId] = useState<string>(PROJECT_FILE_GROUPS[0].id);
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [copiedId, setCopiedId] = useState<string | null>(null);

  const totalFiles = useMemo(() => PROJECT_FILE_GROUPS.reduce((sum, g) => sum + g.files.length, 0), []);

  const filteredFiles = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) {
      return PROJECT_FILE_GROUPS.find((g) => g.id === selectedGroupId)?.files ?? [];
    }
    return PROJECT_FILE_GROUPS.flatMap((g) => g.files).filter((f) => f.toLowerCase().includes(q));
  }, [searchQuery, selectedGroupId]);

  const handleCopy = (id: string, text: string) => {
    navigator.clipboard?.writeText(text).catch(() => {});
    setCopiedId(id);
    window.setTimeout(() => setCopiedId((prev) => (prev === id ? null : prev)), 2000);
  };

  return (
    <div className="min-h-screen bg-[#E9E9ED] p-3 sm:p-7 flex items-center justify-center font-sans text-[#1D1D1F]">
      <div className="w-full max-w-6xl rounded-2xl bg-white/95 backdrop-blur-xl shadow-2xl border border-black/10 overflow-hidden flex flex-col">
        {/* macOS Window Chrome */}
        <header className="px-4 py-3 bg-[#F6F6F8] border-b border-black/10 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2.5">
            <div className="flex items-center gap-1.5">
              <span className="w-3 h-3 rounded-full bg-[#FF5F57] border border-black/10" />
              <span className="w-3 h-3 rounded-full bg-[#FEBC2E] border border-black/10" />
              <span className="w-3 h-3 rounded-full bg-[#28C840] border border-black/10" />
            </div>
            <div className="ml-2 flex items-center gap-2.5">
              <img src="/app-icon.png" alt="FinderX" className="w-6 h-6 object-contain rounded-md shadow-sm" />
              <span className="text-sm font-semibold tracking-tight">FinderX</span>
              <span className="text-xs font-mono text-neutral-500">com.finderx.app</span>
            </div>
          </div>

          <div className="flex items-center gap-2.5">
            <span className="hidden md:inline-flex items-center gap-1.5 text-xs text-emerald-700 bg-emerald-50 border border-emerald-200 px-2.5 py-1 rounded-md font-medium">
              <CheckCircle2 className="w-3.5 h-3.5" />
              {totalFiles} Files Ready • Zero TODOs
            </span>
            <a
              href="/FinderX-GitHub-Project.zip"
              download="FinderX-GitHub-Project.zip"
              className="inline-flex items-center gap-2 px-3.5 py-1.5 rounded-lg bg-[#007AFF] hover:bg-[#0066D6] text-white text-xs font-semibold shadow-sm transition-colors"
            >
              <Download className="w-3.5 h-3.5" />
              <span>Download GitHub ZIP (1.0 MB)</span>
            </a>
          </div>
        </header>

        {/* Main Split Layout */}
        <div className="grid grid-cols-1 lg:grid-cols-12 min-h-[600px]">
          {/* Sidebar */}
          <aside className="lg:col-span-3 bg-[#F3F3F6] border-b lg:border-b-0 lg:border-r border-black/10 p-3 flex flex-col justify-between">
            <div className="space-y-4">
              <div>
                <div className="px-2.5 py-1 text-[11px] font-semibold uppercase tracking-wider text-neutral-500">
                  GitHub Build Center
                </div>
                <nav className="mt-1 space-y-1">
                  <button
                    onClick={() => setActiveTab('github')}
                    className={`w-full text-left px-3 py-2 rounded-lg text-sm flex items-center gap-2.5 transition-colors ${
                      activeTab === 'github'
                        ? 'bg-[#007AFF]/12 text-[#007AFF] font-semibold'
                        : 'text-neutral-700 hover:bg-black/5'
                    }`}
                  >
                    <GitBranch className="w-4 h-4 shrink-0" />
                    <span>Build on GitHub</span>
                  </button>
                  <button
                    onClick={() => setActiveTab('explorer')}
                    className={`w-full text-left px-3 py-2 rounded-lg text-sm flex items-center gap-2.5 transition-colors ${
                      activeTab === 'explorer'
                        ? 'bg-[#007AFF]/12 text-[#007AFF] font-semibold'
                        : 'text-neutral-700 hover:bg-black/5'
                    }`}
                  >
                    <Folder className="w-4 h-4 shrink-0" />
                    <span>Project Files ({totalFiles})</span>
                  </button>
                  <button
                    onClick={() => setActiveTab('workflow')}
                    className={`w-full text-left px-3 py-2 rounded-lg text-sm flex items-center gap-2.5 transition-colors ${
                      activeTab === 'workflow'
                        ? 'bg-[#007AFF]/12 text-[#007AFF] font-semibold'
                        : 'text-neutral-700 hover:bg-black/5'
                    }`}
                  >
                    <Play className="w-4 h-4 shrink-0" />
                    <span>CI Pipeline Steps</span>
                  </button>
                </nav>
              </div>

              <div className="pt-3 border-t border-black/10">
                <div className="px-2.5 py-1 text-[11px] font-semibold uppercase tracking-wider text-neutral-500">
                  Android Target Spec
                </div>
                <dl className="mt-1.5 px-2.5 space-y-1.5 text-xs">
                  <div className="flex justify-between">
                    <dt className="text-neutral-500">AGP / Gradle</dt>
                    <dd className="font-mono font-medium">8.5.2 / 8.7</dd>
                  </div>
                  <div className="flex justify-between">
                    <dt className="text-neutral-500">Kotlin / JDK</dt>
                    <dd className="font-mono font-medium">2.0.20 / 17</dd>
                  </div>
                  <div className="flex justify-between">
                    <dt className="text-neutral-500">Compose BOM</dt>
                    <dd className="font-mono font-medium">2024.09.03</dd>
                  </div>
                  <div className="flex justify-between">
                    <dt className="text-neutral-500">SDK Range</dt>
                    <dd className="font-mono font-medium">min 26 • target 34</dd>
                  </div>
                </dl>
              </div>
            </div>

            <div className="mt-6 p-3 rounded-xl bg-white border border-black/8 space-y-1.5 text-xs text-neutral-600">
              <div className="font-semibold text-neutral-900 flex items-center gap-1.5">
                <Shield className="w-3.5 h-3.5 text-emerald-600" />
                Zero-Bloat Guarantee
              </div>
              <p className="leading-relaxed">
                No ads, no trackers, no analytics, no billing SDKs. Both{' '}
                <code className="font-mono text-[11px] bg-black/5 px-1 rounded">FinderX-debug.apk</code> and{' '}
                <code className="font-mono text-[11px] bg-black/5 px-1 rounded">FinderX-release.apk</code> build out of the box.
              </p>
            </div>
          </aside>

          {/* Main Content Pane */}
          <main className="lg:col-span-9 p-5 sm:p-7 bg-white overflow-y-auto">
            {activeTab === 'github' && (
              <div className="space-y-6">
                <div className="flex flex-wrap items-start justify-between gap-4 pb-5 border-b border-black/10">
                  <div>
                    <h1 className="text-xl font-semibold tracking-tight text-neutral-900">
                      Build FinderX APK on GitHub Actions
                    </h1>
                    <p className="text-sm text-neutral-500 mt-1">
                      All {totalFiles} Kotlin, Compose, Gradle, and CI files are saved in the workspace and bundled into a standalone GitHub-ready archive.
                    </p>
                  </div>
                  <a
                    href="/FinderX-GitHub-Project.zip"
                    download="FinderX-GitHub-Project.zip"
                    className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-[#1D1D1F] hover:bg-neutral-800 text-white text-sm font-semibold shadow-sm transition-colors"
                  >
                    <Download className="w-4 h-4" />
                    <span>Download FinderX-GitHub-Project.zip</span>
                  </a>
                </div>

                {/* Two Pathways */}
                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                  <div className="p-4 rounded-xl bg-[#F7F7FA] border border-black/8 space-y-2">
                    <div className="text-xs font-semibold uppercase tracking-wider text-[#007AFF]">
                      Option 1 • Direct Workspace Push
                    </div>
                    <h2 className="text-sm font-semibold text-neutral-900">
                      Push This Workspace Directly to GitHub
                    </h2>
                    <p className="text-xs text-neutral-600 leading-relaxed">
                      The root <code className="font-mono bg-black/5 px-1 rounded">.github/workflows/android.yml</code> is pre-configured with{' '}
                      <code className="font-mono bg-black/5 px-1 rounded">working-directory: FinderX</code>. Push this repo to GitHub and Actions will immediately compile both APKs.
                    </p>
                  </div>

                  <div className="p-4 rounded-xl bg-[#F7F7FA] border border-black/8 space-y-2">
                    <div className="text-xs font-semibold uppercase tracking-wider text-emerald-700">
                      Option 2 • Clean Standalone Android Repo
                    </div>
                    <h2 className="text-sm font-semibold text-neutral-900">
                      Download ZIP &amp; Push to a Fresh Repository
                    </h2>
                    <p className="text-xs text-neutral-600 leading-relaxed">
                      Download <code className="font-mono bg-black/5 px-1 rounded">FinderX-GitHub-Project.zip</code> above. It contains the pure Android Gradle project at root with its own{' '}
                      <code className="font-mono bg-black/5 px-1 rounded">.github/workflows/android.yml</code> and executable <code className="font-mono bg-black/5 px-1 rounded">gradlew</code>.
                    </p>
                  </div>
                </div>

                {/* Push Commands */}
                <section className="space-y-2.5">
                  <div className="flex items-center gap-2 text-sm font-semibold text-neutral-900">
                    <Terminal className="w-4 h-4 text-[#007AFF]" />
                    <span>1. Push Standalone Project &amp; Trigger Build</span>
                  </div>
                  <CodeSnippet id="push" code={PUSH_COMMANDS} copiedId={copiedId} onCopy={handleCopy} />
                  <p className="text-xs text-neutral-500">
                    Open your repository on GitHub → <strong>Actions</strong> → <strong>Build FinderX Android APK</strong> → download <strong>FinderX-APKs</strong> containing{' '}
                    <code className="font-mono">FinderX-debug.apk</code> and <code className="font-mono">FinderX-release.apk</code>.
                  </p>
                </section>

                {/* Release Keystore Secrets */}
                <section className="space-y-2.5">
                  <div className="flex items-center gap-2 text-sm font-semibold text-neutral-900">
                    <KeyRound className="w-4 h-4 text-[#FF9500]" />
                    <span>2. Optional: Signed Release APK Secrets</span>
                  </div>
                  <p className="text-xs text-neutral-600 leading-relaxed">
                    Without secrets, CI automatically falls back to debug signing so your build never fails. For a production-signed release APK, generate a keystore and add{' '}
                    <code className="font-mono bg-black/5 px-1 rounded">KEYSTORE_BASE64</code>,{' '}
                    <code className="font-mono bg-black/5 px-1 rounded">KEYSTORE_PASSWORD</code>,{' '}
                    <code className="font-mono bg-black/5 px-1 rounded">KEY_ALIAS</code>, and{' '}
                    <code className="font-mono bg-black/5 px-1 rounded">KEY_PASSWORD</code> under{' '}
                    <strong>Settings → Secrets and variables → Actions</strong>:
                  </p>
                  <CodeSnippet id="keystore" code={KEYSTORE_COMMANDS} copiedId={copiedId} onCopy={handleCopy} />
                </section>

                {/* Tag Release */}
                <section className="space-y-2.5">
                  <div className="flex items-center gap-2 text-sm font-semibold text-neutral-900">
                    <GitBranch className="w-4 h-4 text-emerald-600" />
                    <span>3. Optional: Auto-Publish GitHub Release</span>
                  </div>
                  <CodeSnippet id="tag" code={RELEASE_TAG_COMMANDS} copiedId={copiedId} onCopy={handleCopy} />
                </section>
              </div>
            )}

            {activeTab === 'explorer' && (
              <div className="space-y-5">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <h1 className="text-lg font-semibold text-neutral-900">FinderX Source Explorer</h1>
                    <p className="text-xs text-neutral-500">All {totalFiles} production files verified on disk and packaged in the ZIP</p>
                  </div>
                  <div className="relative w-full sm:w-64">
                    <Search className="w-3.5 h-3.5 text-neutral-400 absolute left-3 top-1/2 -translate-y-1/2" />
                    <input
                      type="text"
                      value={searchQuery}
                      onChange={(e) => setSearchQuery(e.target.value)}
                      placeholder={`Filter ${totalFiles} files...`}
                      className="w-full pl-8 pr-3 py-1.5 text-xs rounded-lg bg-[#F3F3F6] border border-black/10 focus:outline-none focus:ring-2 focus:ring-[#007AFF]/40"
                    />
                  </div>
                </div>

                {!searchQuery && (
                  <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-2">
                    {PROJECT_FILE_GROUPS.map((group) => {
                      const selected = group.id === selectedGroupId;
                      return (
                        <button
                          key={group.id}
                          onClick={() => setSelectedGroupId(group.id)}
                          className={`text-left p-3 rounded-xl border transition-colors flex items-start gap-2.5 ${
                            selected
                              ? 'bg-[#007AFF]/8 border-[#007AFF]/40'
                              : 'bg-[#FAFAFC] border-black/8 hover:bg-black/[0.03]'
                          }`}
                        >
                          <div className="mt-0.5 shrink-0">{group.icon}</div>
                          <div className="min-w-0">
                            <div className="text-xs font-semibold text-neutral-900 truncate">{group.title}</div>
                            <div className="text-[11px] text-neutral-500 mt-0.5">{group.badge}</div>
                          </div>
                        </button>
                      );
                    })}
                  </div>
                )}

                <div className="rounded-xl border border-black/10 overflow-hidden divide-y divide-black/6">
                  {filteredFiles.length === 0 ? (
                    <div className="p-8 text-center text-xs text-neutral-500">No files match "{searchQuery}"</div>
                  ) : (
                    filteredFiles.map((filePath) => (
                      <div key={filePath} className="px-3.5 py-2.5 bg-white hover:bg-[#F7F7FA] flex items-center justify-between gap-3">
                        <span className="font-mono text-xs text-neutral-800 truncate">{filePath}</span>
                        <span className="text-[11px] text-emerald-700 font-medium shrink-0">Included</span>
                      </div>
                    ))
                  )}
                </div>
              </div>
            )}

            {activeTab === 'workflow' && (
              <div className="space-y-5">
                <div>
                  <h1 className="text-lg font-semibold text-neutral-900">GitHub Actions Pipeline (`android.yml`)</h1>
                  <p className="text-xs text-neutral-500 mt-0.5">
                    Runs on <code className="font-mono">ubuntu-latest</code> on every push to <code className="font-mono">main</code>/<code className="font-mono">master</code>, pull request, version tag <code className="font-mono">v*</code>, or manual dispatch.
                  </p>
                </div>

                <div className="space-y-2.5">
                  {WORKFLOW_STEPS.map((item) => (
                    <div
                      key={item.step}
                      className="p-3.5 rounded-xl bg-[#F7F7FA] border border-black/8 flex items-center gap-3.5"
                    >
                      <span className="w-7 h-7 rounded-lg bg-[#007AFF]/12 text-[#007AFF] font-mono text-xs font-semibold flex items-center justify-center shrink-0">
                        {item.step}
                      </span>
                      <div className="min-w-0">
                        <div className="text-sm font-medium text-neutral-900">{item.name}</div>
                        <div className="text-xs font-mono text-neutral-500 truncate">{item.detail}</div>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            )}
          </main>
        </div>
      </div>
    </div>
  );
}
