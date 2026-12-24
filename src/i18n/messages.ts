/**
 * UI strings for the Ironclax OS web console.
 *
 * English is the source of truth: `MessageKey` is derived from it, and every
 * locale dictionary is typed as `Record<MessageKey, string>`, so a missing
 * translation is a compile error rather than a silent fallback string.
 */

export type Locale = 'en' | 'ar' | 'es' | 'de' | 'fr' | 'it' | 'ru';

export interface LocaleOption {
  code: Locale;
  nativeName: string;
  shortCode: string;
}

export const LOCALE_OPTIONS: readonly LocaleOption[] = [
  { code: 'en', nativeName: 'English', shortCode: 'EN' },
  { code: 'ar', nativeName: 'العربية', shortCode: 'AR' },
  { code: 'es', nativeName: 'Español', shortCode: 'ES' },
  { code: 'de', nativeName: 'Deutsch', shortCode: 'DE' },
  { code: 'fr', nativeName: 'Français', shortCode: 'FR' },
  { code: 'it', nativeName: 'Italiano', shortCode: 'IT' },
  { code: 'ru', nativeName: 'Русский', shortCode: 'RU' },
] as const;

export const LOCALE_STORAGE_KEY = 'kioskos_locale_v1';

const en = {
  'lang.label': 'Change language',
  'lang.toArabic': 'العربية',
  'lang.toEnglish': 'English',

  'nav.sectionsLabel': 'Workspace sections',
  'nav.features': 'Features',
  'nav.featuresShort': 'Features',
  'nav.growth': 'Growth',
  'nav.growthShort': 'Grow',
  'nav.policy': 'Policy',
  'nav.policyShort': 'Policy',
  'nav.pc': 'PC Sync',
  'nav.pcShort': 'PC',
  'nav.adb': 'Provision',
  'nav.adbShort': 'ADB',

  'sync.action': 'Sync',
  'sync.synced': 'Synced',

  'theme.toLight': 'Switch to light mode',
  'theme.toDark': 'Switch to dark mode',
  'theme.lightMode': 'Light mode',
  'theme.darkMode': 'Dark mode',

  'download.apk': 'Download Ironclax OS',
  'download.apkAria': 'Download the Ironclax OS Android APK',
  // {size} and {version} are filled from src/generated/apkMeta.ts.
  'download.apkTitle': 'Download the Ironclax OS APK ({size} MB, v{version})',
  'download.apkNotes': 'Free download · v{version} · Works offline · No account needed',

  'hero.eyebrow': 'System-level Android lockdown',
  'hero.title': 'Quit doomscrolling and porn or buy a new phone',
  'hero.lead':
    'Ironclax OS locks down your Android device at the system level—permanently blocking porn, social media, and unwanted apps. Not even a factory reset can undo it (toggleable).',
  'hero.cta': 'Download Ironclax OS APK',
  'hero.meta': 'Version {version} · {size} MB',
  'hero.bullet.reset': 'Survives factory resets',
  'hero.bullet.block': 'Porn & social media blocked',
  'hero.bullet.allowlist': 'Strict app allowlist',
  'hero.bullet.bypass': 'No bypass, no off switch',
  'hero.imageAlt': 'A phone sealed inside a steel shield vault',

  'features.eyebrow': 'Why Ironclax OS',
  'features.title': 'Six locks. No back doors.',
  'features.lead': 'Set your rules once, lock them in, and get your attention back.',
  'features.tag': 'Permanent',
  'features.survives.title': 'Survives Factory Resets',
  'features.survives.body':
    'Enforced at the hardware/system level. Wiping or resetting the phone will not remove the lock—the only way around it is buying a new phone.',
  'features.porn.title': 'Hardcore Porn & Adult Content Block',
  'features.porn.body':
    'System-wide blocking that eliminates adult websites and explicit content permanently with zero bypasses.',
  'features.social.title': 'Total Social Media Lockdown',
  'features.social.body':
    "Blocks distracting social media platforms and short-form video feeds at the OS level so you can't reinstall or sneak around them.",
  'features.allowlist.title': 'Strict App Allowlist (Kiosk Lockdown)',
  'features.allowlist.body':
    'Restricts the device strictly to the essential apps and tools you approve, turning your smartphone into a pure utility device.',
  'features.tamper.title': 'Tamper & Bypass Proof',
  'features.tamper.body':
    'Prevents uninstalling the APK, disabling Device Owner permissions, sideloading blocked apps, or escaping via Safe Mode.',
  'features.willpower.title': 'No Willpower Needed',
  'features.willpower.body':
    'Set your rules once and lock them in. Once active, there is no “off” switch or moment-of-weakness override.',

  'notice.title': 'Warning',
  'notice.body':
    'Ironclax OS is permanent by design. Make sure you are ready before installing—not even a factory reset will revert your device.',

  'footer.copyright': '© 2026 Ironclax OS · Proprietary software and UI.',
  'footer.terms': 'Terms',
  'footer.licensing': 'Licensing',
} as const;

export type MessageKey = keyof typeof en;

const ar: Record<MessageKey, string> = {
  'lang.label': 'غيّر اللغة',
  'lang.toArabic': 'العربية',
  'lang.toEnglish': 'English',

  'nav.sectionsLabel': 'أقسام مساحة الشغل',
  'nav.features': 'المزايا',
  'nav.featuresShort': 'المزايا',
  'nav.growth': 'النمو',
  'nav.growthShort': 'نمو',
  'nav.policy': 'السياسة',
  'nav.policyShort': 'السياسة',
  'nav.pc': 'مزامنة الكمبيوتر',
  'nav.pcShort': 'PC',
  'nav.adb': 'تجهيز الجهاز',
  'nav.adbShort': 'ADB',

  'sync.action': 'زامن',
  'sync.synced': 'متزامن',

  'theme.toLight': 'حوّل للوضع الفاتح',
  'theme.toDark': 'حوّل للوضع الغامق',
  'theme.lightMode': 'الوضع الفاتح',
  'theme.darkMode': 'الوضع الغامق',

  'download.apk': 'نزّل Ironclax OS',
  'download.apkAria': 'نزّل تطبيق Ironclax OS لأندرويد',
  'download.apkTitle': 'نزّل ملف Ironclax OS APK ({size} ميجا، إصدار {version})',
  'download.apkNotes': 'تنزيل مجاني · إصدار {version} · شغال من غير نت · من غير حساب',

  'hero.eyebrow': 'قفل على مستوى نظام أندرويد',
  'hero.title': 'اطلع من الدوم سكرولنج والإباحية… أو اشتري موبايل جديد',
  'hero.lead':
    'Ironclax OS بيقفل موبايلك على مستوى النظام، وبيمنع الإباحية والسوشيال ميديا والتطبيقات اللي مش عايزها بشكل دايم. حتى ضبط المصنع مش هيرجّع القفل (وتقدر تقفله).',
  'hero.cta': 'نزّل Ironclax OS APK',
  'hero.meta': 'إصدار {version} · {size} ميجا',
  'hero.bullet.reset': 'بيفضل بعد ضبط المصنع',
  'hero.bullet.block': 'الإباحية والسوشيال ميديا مقفولين',
  'hero.bullet.allowlist': 'قائمة تطبيقات صارمة',
  'hero.bullet.bypass': 'مفيش تجاوز ولا زرار إيقاف',
  'hero.imageAlt': 'موبايل مقفول جوه خزنة درع صلب',

  'features.eyebrow': 'ليه Ironclax OS',
  'features.title': 'ستة أقفال. مفيش أبواب ورا.',
  'features.lead': 'ظبط قواعدك مرة واحدة، اقفلها، وارجّع تركيزك.',
  'features.tag': 'دايم',
  'features.survives.title': 'بيفضل بعد ضبط المصنع',
  'features.survives.body':
    'مفروض على مستوى الجهاز والنظام. مسح الموبايل أو ضبطه مش هيشيل القفل — الحاجة الوحيدة اللي هتخلصك منه إنك تشتري موبايل جديد.',
  'features.porn.title': 'قفل قوي للإباحية والمحتوى للكبار',
  'features.porn.body':
    'حظر على مستوى النظام بيشيل مواقع الكبار والمحتوى الصريح بشكل دايم ومن غير أي تجاوز.',
  'features.social.title': 'قفل كامل للسوشيال ميديا',
  'features.social.body':
    'بيقفل منصات السوشيال المشتتة وخلاصات الفيديو القصيرة على مستوى النظام، فمش هتقدر تسطبها تاني ولا تلتف عليها.',
  'features.allowlist.title': 'قائمة تطبيقات صارمة (قفل الكشك)',
  'features.allowlist.body':
    'بيحصر الموبايل في التطبيقات والأدوات اللي توافق عليها بس، فيبقى الموبايل أداة نافعة على الآخر.',
  'features.tamper.title': 'صعب تتجاوزه أو تعبث فيه',
  'features.tamper.body':
    'بيمنع شيل التطبيق، أو تعطيل صلاحيات مالك الجهاز، أو تسطيب تطبيقات مقفولة، أو الهروب من الوضع الآمن.',
  'features.willpower.title': 'مش محتاج إرادة',
  'features.willpower.body':
    'ظبط قواعدك مرة واحدة واقفلها. بعد ما يشتغل مفيش زرار إيقاف ولا لحظة ضعف تعدي منها.',

  'notice.title': 'خد بالك',
  'notice.body':
    'Ironclax OS دايم بالتصميم. اتأكد إنك جاهز قبل ما تسطّبه — حتى ضبط المصنع مش هيرجّع موبايلك.',

  'footer.copyright': '© 2026 Ironclax OS · برنامج وواجهة مملوكة.',
  'footer.terms': 'الشروط',
  'footer.licensing': 'الترخيص',
};

const es: Record<MessageKey, string> = {
  'lang.label': 'Cambiar idioma',
  'lang.toArabic': 'العربية',
  'lang.toEnglish': 'English',

  'nav.sectionsLabel': 'Secciones del espacio de trabajo',
  'nav.features': 'Funciones',
  'nav.featuresShort': 'Funciones',
  'nav.growth': 'Progreso',
  'nav.growthShort': 'Progreso',
  'nav.policy': 'Políticas',
  'nav.policyShort': 'Políticas',
  'nav.pc': 'Sincronización PC',
  'nav.pcShort': 'PC',
  'nav.adb': 'Aprovisionar',
  'nav.adbShort': 'ADB',

  'sync.action': 'Sincronizar',
  'sync.synced': 'Sincronizado',

  'theme.toLight': 'Cambiar a modo claro',
  'theme.toDark': 'Cambiar a modo oscuro',
  'theme.lightMode': 'Modo claro',
  'theme.darkMode': 'Modo oscuro',

  'download.apk': 'Descargar Ironclax OS',
  'download.apkAria': 'Descargar el APK de Android de Ironclax OS',
  'download.apkTitle': 'Descargar el APK de Ironclax OS ({size} MB, v{version})',
  'download.apkNotes': 'Descarga gratuita · v{version} · Funciona sin conexión · Sin cuenta',

  'hero.eyebrow': 'Bloqueo de Android a nivel de sistema',
  'hero.title': 'Deja el scroll infinito y el porno o compra un teléfono nuevo',
  'hero.lead':
    'Ironclax OS bloquea tu dispositivo Android a nivel de sistema, impidiendo de forma permanente el acceso a pornografía, redes sociales y apps no autorizadas. Ni siquiera un restablecimiento de fábrica lo elimina (configurable).',
  'hero.cta': 'Descargar APK de Ironclax OS',
  'hero.meta': 'Versión {version} · {size} MB',
  'hero.bullet.reset': 'Resiste restablecimientos de fábrica',
  'hero.bullet.block': 'Porno y redes sociales bloqueados',
  'hero.bullet.allowlist': 'Lista blanca estricta de apps',
  'hero.bullet.bypass': 'Sin atajos ni botón de apagado',
  'hero.imageAlt': 'Un teléfono sellado dentro de una bóveda blindada de acero',

  'features.eyebrow': 'Por qué Ironclax OS',
  'features.title': 'Seis candados. Sin puertas traseras.',
  'features.lead': 'Configura tus reglas una vez, bloquéalas y recupera tu atención.',
  'features.tag': 'Permanente',
  'features.survives.title': 'Resiste restablecimientos de fábrica',
  'features.survives.body':
    'Aplicado a nivel de hardware y sistema. Borrar o restablecer el teléfono no quitará el bloqueo; la única salida es comprar otro teléfono.',
  'features.porn.title': 'Bloqueo total de pornografía y contenido adulto',
  'features.porn.body':
    'Bloqueo en todo el sistema que elimina sitios web para adultos y contenido explícito de manera permanente y sin evasiones.',
  'features.social.title': 'Bloqueo completo de redes sociales',
  'features.social.body':
    'Bloquea plataformas sociales adictivas y feeds de video corto a nivel del SO para que no puedas reinstalarlos ni esquivarlos.',
  'features.allowlist.title': 'Lista blanca estricta de apps (Modo Kiosco)',
  'features.allowlist.body':
    'Restringe el dispositivo estrictamente a las apps y herramientas esenciales que apruebes, convirtiendo tu móvil en una herramienta pura.',
  'features.tamper.title': 'A prueba de manipulaciones y evasiones',
  'features.tamper.body':
    'Impide desinstalar el APK, desactivar los permisos de Device Owner, instalar apps bloqueadas o escapar mediante el Modo Seguro.',
  'features.willpower.title': 'Sin depender de fuerza de voluntad',
  'features.willpower.body':
    'Define tus reglas una vez y fíjalas. Una vez activado, no hay botón de apagado ni excepción en un momento de debilidad.',

  'notice.title': 'Advertencia',
  'notice.body':
    'Ironclax OS es permanente por diseño. Asegúrate de estar listo antes de instalarlo: ni un restablecimiento de fábrica revertirá tu dispositivo.',

  'footer.copyright': '© 2026 Ironclax OS · Software e interfaz propietarios.',
  'footer.terms': 'Términos',
  'footer.licensing': 'Licencia',
};

const de: Record<MessageKey, string> = {
  'lang.label': 'Sprache ändern',
  'lang.toArabic': 'العربية',
  'lang.toEnglish': 'English',

  'nav.sectionsLabel': 'Arbeitsbereiche',
  'nav.features': 'Funktionen',
  'nav.featuresShort': 'Funktionen',
  'nav.growth': 'Fortschritt',
  'nav.growthShort': 'Fortschritt',
  'nav.policy': 'Richtlinien',
  'nav.policyShort': 'Richtlinien',
  'nav.pc': 'PC-Sync',
  'nav.pcShort': 'PC',
  'nav.adb': 'Einrichten',
  'nav.adbShort': 'ADB',

  'sync.action': 'Synchronisieren',
  'sync.synced': 'Synchronisiert',

  'theme.toLight': 'Zum hellen Modus wechseln',
  'theme.toDark': 'Zum dunklen Modus wechseln',
  'theme.lightMode': 'Heller Modus',
  'theme.darkMode': 'Dunkler Modus',

  'download.apk': 'Ironclax OS herunterladen',
  'download.apkAria': 'Ironclax OS Android-APK herunterladen',
  'download.apkTitle': 'Ironclax OS APK herunterladen ({size} MB, v{version})',
  'download.apkNotes': 'Kostenloser Download · v{version} · Offline nutzbar · Kein Konto nötig',

  'hero.eyebrow': 'Systemweite Android-Sperre',
  'hero.title': 'Beende Doomscrolling und Pornos oder kauf ein neues Handy',
  'hero.lead':
    'Ironclax OS sperrt dein Android-Gerät auf Systemebene und blockiert Pornografie, soziale Medien und unerwünschte Apps dauerhaft. Selbst ein Werksreset hebt dies nicht auf (umschaltbar).',
  'hero.cta': 'Ironclax OS APK herunterladen',
  'hero.meta': 'Version {version} · {size} MB',
  'hero.bullet.reset': 'Übersteht Werksresets',
  'hero.bullet.block': 'Pornos & Social Media gesperrt',
  'hero.bullet.allowlist': 'Strikte App-Positivliste',
  'hero.bullet.bypass': 'Kein Bypass, kein Ausschalter',
  'hero.imageAlt': 'Ein Smartphone versiegelt in einem Stahltresor',

  'features.eyebrow': 'Warum Ironclax OS',
  'features.title': 'Sechs Schlösser. Keine Hintertüren.',
  'features.lead': 'Lege deine Regeln einmal fest, sperre sie ein und hol dir deine Aufmerksamkeit zurück.',
  'features.tag': 'Dauerhaft',
  'features.survives.title': 'Übersteht Werksresets',
  'features.survives.body':
    'Auf Hardware- und Systemebene durchgesetzt. Löschen oder Zurücksetzen entfernt die Sperre nicht – der einzige Ausweg ist ein neues Gerät.',
  'features.porn.title': 'Strikter Schutz vor Pornografie & Erwachseneninhalten',
  'features.porn.body':
    'Systemweite Sperre, die Erwachsenen-Websites und explizite Inhalte dauerhaft und ohne Umgehungsmöglichkeiten blockiert.',
  'features.social.title': 'Vollständige Social-Media-Sperre',
  'features.social.body':
    'Blockiert ablenkende soziale Netzwerke und Kurzvideo-Feeds auf OS-Ebene, sodass du sie weder neu installieren noch umgehen kannst.',
  'features.allowlist.title': 'Strenge App-Positivliste (Kiosk-Sperre)',
  'features.allowlist.body':
    'Beschränkt das Gerät strikt auf von dir genehmigte Werkzeuge und macht dein Smartphone zu einem reinen Arbeitsgerät.',
  'features.tamper.title': 'Manipulations- & umgehungssicher',
  'features.tamper.body':
    'Verhindert die Deinstallation der APK, das Entziehen der Device-Owner-Rechte, das Sideloading blockierter Apps oder die Flucht über den abgesicherten Modus.',
  'features.willpower.title': 'Keine Willenskraft nötig',
  'features.willpower.body':
    'Einmal Regeln festlegen und verriegeln. Einmal aktiv, gibt es keinen Ausschalter und keine Ausnahme im Moment der Schwäche.',

  'notice.title': 'Warnung',
  'notice.body':
    'Ironclax OS ist konstruktionsbedingt dauerhaft. Stelle sicher, dass du bereit bist, bevor du es installierst – selbst ein Werksreset setzt das Gerät nicht zurück.',

  'footer.copyright': '© 2026 Ironclax OS · Proprietäre Software und Benutzeroberfläche.',
  'footer.terms': 'Bedingungen',
  'footer.licensing': 'Lizenzierung',
};

const fr: Record<MessageKey, string> = {
  'lang.label': 'Changer de langue',
  'lang.toArabic': 'العربية',
  'lang.toEnglish': 'English',

  'nav.sectionsLabel': 'Sections de l’espace de travail',
  'nav.features': 'Fonctionnalités',
  'nav.featuresShort': 'Atouts',
  'nav.growth': 'Progrès',
  'nav.growthShort': 'Progrès',
  'nav.policy': 'Règles',
  'nav.policyShort': 'Règles',
  'nav.pc': 'Synchro PC',
  'nav.pcShort': 'PC',
  'nav.adb': 'Provisionner',
  'nav.adbShort': 'ADB',

  'sync.action': 'Synchroniser',
  'sync.synced': 'Synchronisé',

  'theme.toLight': 'Passer au mode clair',
  'theme.toDark': 'Passer au mode sombre',
  'theme.lightMode': 'Mode clair',
  'theme.darkMode': 'Mode sombre',

  'download.apk': 'Télécharger Ironclax OS',
  'download.apkAria': 'Télécharger l’APK Android d’Ironclax OS',
  'download.apkTitle': 'Télécharger l’APK Ironclax OS ({size} Mo, v{version})',
  'download.apkNotes': 'Téléchargement gratuit · v{version} · Fonctionne hors ligne · Sans compte',

  'hero.eyebrow': 'Verrouillage Android au niveau système',
  'hero.title': 'Arrêtez le doomscrolling et le porno ou achetez un nouveau téléphone',
  'hero.lead':
    'Ironclax OS verrouille votre appareil Android au niveau système, bloquant durablement la pornographie, les réseaux sociaux et les applications indésirables. Même une réinitialisation d’usine ne l’annule pas (activable/désactivable).',
  'hero.cta': 'Télécharger l’APK Ironclax OS',
  'hero.meta': 'Version {version} · {size} Mo',
  'hero.bullet.reset': 'Résiste aux réinitialisations d’usine',
  'hero.bullet.block': 'Porno et réseaux sociaux bloqués',
  'hero.bullet.allowlist': 'Liste blanche stricte d’applications',
  'hero.bullet.bypass': 'Aucun contournement, aucun interrupteur',
  'hero.imageAlt': 'Un téléphone scellé dans un coffre-fort en acier blindé',

  'features.eyebrow': 'Pourquoi Ironclax OS',
  'features.title': 'Six verrous. Aucune porte dérobée.',
  'features.lead': 'Définissez vos règles une fois, verrouillez-les et reprenez le contrôle de votre attention.',
  'features.tag': 'Permanent',
  'features.survives.title': 'Résiste aux réinitialisations d’usine',
  'features.survives.body':
    'Appliqué au niveau matériel et système. Effacer ou réinitialiser le téléphone ne retire pas le verrou : la seule issue est d’acheter un autre téléphone.',
  'features.porn.title': 'Blocage strict du porno et des contenus adultes',
  'features.porn.body':
    'Blocage à l’échelle du système qui supprime durablement l’accès aux sites adultes et contenus explicites sans contournement.',
  'features.social.title': 'Verrouillage total des réseaux sociaux',
  'features.social.body':
    'Bloque les plateformes sociales distrayantes et les flux de vidéos courtes au niveau du système afin d’empêcher toute réinstallation ou contournement.',
  'features.allowlist.title': 'Liste blanche stricte (Verrouillage Kiosque)',
  'features.allowlist.body':
    'Limite strictement l’appareil aux applications et outils essentiels que vous approuvez, transformant votre smartphone en pur outil utilitaire.',
  'features.tamper.title': 'Inviolable et anti-contournement',
  'features.tamper.body':
    'Empêche la désinstallation de l’APK, la révocation du mode Device Owner, le sideloading d’apps bloquées ou l’évasion via le Mode sans échec.',
  'features.willpower.title': 'Aucune volonté requise',
  'features.willpower.body':
    'Fixez vos règles une fois pour toutes et verrouillez-les. Une fois activé, il n’y a ni bouton d’arrêt ni passe-droit en cas de faiblesse.',

  'notice.title': 'Avertissement',
  'notice.body':
    'Ironclax OS est permanent par conception. Assurez-vous d’être prêt avant de l’installer : même une réinitialisation d’usine ne réinitialisera pas votre appareil.',

  'footer.copyright': '© 2026 Ironclax OS · Logiciel et interface propriétaires.',
  'footer.terms': 'Conditions',
  'footer.licensing': 'Licence',
};

const it: Record<MessageKey, string> = {
  'lang.label': 'Cambia lingua',
  'lang.toArabic': 'العربية',
  'lang.toEnglish': 'English',

  'nav.sectionsLabel': 'Sezioni area di lavoro',
  'nav.features': 'Funzioni',
  'nav.featuresShort': 'Funzioni',
  'nav.growth': 'Crescita',
  'nav.growthShort': 'Crescita',
  'nav.policy': 'Criteri',
  'nav.policyShort': 'Criteri',
  'nav.pc': 'Sincronia PC',
  'nav.pcShort': 'PC',
  'nav.adb': 'Configura',
  'nav.adbShort': 'ADB',

  'sync.action': 'Sincronizza',
  'sync.synced': 'Sincronizzato',

  'theme.toLight': 'Passa al tema chiaro',
  'theme.toDark': 'Passa al tema scuro',
  'theme.lightMode': 'Tema chiaro',
  'theme.darkMode': 'Tema scuro',

  'download.apk': 'Scarica Ironclax OS',
  'download.apkAria': 'Scarica l’APK Android di Ironclax OS',
  'download.apkTitle': 'Scarica l’APK di Ironclax OS ({size} MB, v{version})',
  'download.apkNotes': 'Download gratuito · v{version} · Funziona offline · Nessun account richiesto',

  'hero.eyebrow': 'Blocco Android a livello di sistema',
  'hero.title': 'Smetti con doomscrolling e porno o compra un nuovo telefono',
  'hero.lead':
    'Ironclax OS blocca il tuo dispositivo Android a livello di sistema, impedendo in modo permanente l’accesso a pornografia, social media e app indesiderate. Neppure un ripristino ai dati di fabbrica lo rimuove (attivabile/disattivabile).',
  'hero.cta': 'Scarica APK Ironclax OS',
  'hero.meta': 'Versione {version} · {size} MB',
  'hero.bullet.reset': 'Resiste al ripristino di fabbrica',
  'hero.bullet.block': 'Porno e social media bloccati',
  'hero.bullet.allowlist': 'Allowlist rigorosa delle app',
  'hero.bullet.bypass': 'Nessuna elusione, nessun interruttore',
  'hero.imageAlt': 'Uno smartphone sigillato in un caveau blindato d’acciaio',

  'features.eyebrow': 'Perché Ironclax OS',
  'features.title': 'Sei serrature. Nessuna porta sul retro.',
  'features.lead': 'Imposta le regole una volta, bloccale e riprenditi la tua attenzione.',
  'features.tag': 'Permanente',
  'features.survives.title': 'Resiste al ripristino di fabbrica',
  'features.survives.body':
    'Applicato a livello hardware e di sistema. Formattare o ripristinare il telefono non rimuoverà il blocco: l’unica via d’uscita è comprare un altro telefono.',
  'features.porn.title': 'Blocco totale di porno e contenuti per adulti',
  'features.porn.body':
    'Blocco su tutto il sistema che elimina siti per adulti e contenuti espliciti in modo permanente senza possibilità di elusione.',
  'features.social.title': 'Blocco completo dei social media',
  'features.social.body':
    'Blocca piattaforme social che distraggono e feed di video brevi a livello di sistema operativo così non puoi reinstallarli né aggirarli.',
  'features.allowlist.title': 'Allowlist app rigorosa (Blocco Chiosco)',
  'features.allowlist.body':
    'Limita il dispositivo esclusivamente alle app e agli strumenti essenziali approvati da te, trasformando lo smartphone in un puro strumento utile.',
  'features.tamper.title': 'A prova di manomissione ed elusione',
  'features.tamper.body':
    'Impedisce di disinstallare l’APK, revocare i permessi di Device Owner, installare app bloccate via sideload o uscire in Modalità provvisoria.',
  'features.willpower.title': 'Nessuna forza di volontà richiesta',
  'features.willpower.body':
    'Stabilisci le regole una sola volta e sigillale. Una volta attivo, non esiste alcun tasto di spegnimento né eccezione nei momenti di debolezza.',

  'notice.title': 'Avviso',
  'notice.body':
    'Ironclax OS è permanente per progettazione. Assicurati di essere pronto prima di installarlo: nemmeno un ripristino di fabbrica ripristinerà il dispositivo.',

  'footer.copyright': '© 2026 Ironclax OS · Software e interfaccia proprietari.',
  'footer.terms': 'Termini',
  'footer.licensing': 'Licenza',
};

const ru: Record<MessageKey, string> = {
  'lang.label': 'Сменить язык',
  'lang.toArabic': 'العربية',
  'lang.toEnglish': 'English',

  'nav.sectionsLabel': 'Разделы рабочей области',
  'nav.features': 'Функции',
  'nav.featuresShort': 'Функции',
  'nav.growth': 'Развитие',
  'nav.growthShort': 'Развитие',
  'nav.policy': 'Политика',
  'nav.policyShort': 'Политика',
  'nav.pc': 'Синхронизация ПК',
  'nav.pcShort': 'ПК',
  'nav.adb': 'Настройка',
  'nav.adbShort': 'ADB',

  'sync.action': 'Синхр.',
  'sync.synced': 'Синхронизировано',

  'theme.toLight': 'Переключиться на светлую тему',
  'theme.toDark': 'Переключиться на тёмную тему',
  'theme.lightMode': 'Светлая тема',
  'theme.darkMode': 'Тёмная тема',

  'download.apk': 'Скачать Ironclax OS',
  'download.apkAria': 'Скачать Android APK Ironclax OS',
  'download.apkTitle': 'Скачать APK Ironclax OS ({size} МБ, v{version})',
  'download.apkNotes': 'Бесплатная загрузка · v{version} · Работает офлайн · Без аккаунта',

  'hero.eyebrow': 'Системная блокировка Android',
  'hero.title': 'Бросьте думскроллинг и порно или купите новый телефон',
  'hero.lead':
    'Ironclax OS блокирует ваше устройство Android на уровне системы, навсегда закрывая доступ к порнографии, соцсетям и нежелательным приложениям. Даже сброс к заводским настройкам не снимет защиту (отключаемо в политиках).',
  'hero.cta': 'Скачать APK Ironclax OS',
  'hero.meta': 'Версия {version} · {size} МБ',
  'hero.bullet.reset': 'Переживает сброс до заводских настроек',
  'hero.bullet.block': 'Порно и соцсети заблокированы',
  'hero.bullet.allowlist': 'Строгий белый список приложений',
  'hero.bullet.bypass': 'Никакого обхода и кнопки отключения',
  'hero.imageAlt': 'Смартфон, запечатанный внутри стального защитного сейфа',

  'features.eyebrow': 'Почему Ironclax OS',
  'features.title': 'Шесть замков. Без лазеек.',
  'features.lead': 'Задайте правила один раз, закройте их и верните себе внимание.',
  'features.tag': 'Навсегда',
  'features.survives.title': 'Переживает сброс до заводских настроек',
  'features.survives.body':
    'Работает на уровне оборудования и системы. Очистка или сброс телефона не снимут блокировку — единственный обходной путь это покупка нового телефона.',
  'features.porn.title': 'Жёсткая блокировка порно и взрослого контента',
  'features.porn.body':
    'Общесистемная фильтрация навсегда закрывает сайты для взрослых и откровенный контент без возможности обхода.',
  'features.social.title': 'Полная блокировка соцсетей',
  'features.social.body':
    'Блокирует отвлекающие соцсети и ленты коротких видео на уровне ОС, чтобы их нельзя было переустановить или обойти.',
  'features.allowlist.title': 'Строгий белый список (Киоск-режим)',
  'features.allowlist.body':
    'Ограничивает устройство только одобренными вами инструментами, превращая смартфон в строго рабочий аппарат.',
  'features.tamper.title': 'Защита от взлома и обхода',
  'features.tamper.body':
    'Запрещает удаление APK, отзыв прав владельца устройства, установку заблокированных приложений или выход через безопасный режим.',
  'features.willpower.title': 'Сила воли не требуется',
  'features.willpower.body':
    'Настройте ограничения один раз и зафиксируйте их. После включения нет кнопки выключения или поблажки в минуту слабости.',

  'notice.title': 'Предупреждение',
  'notice.body':
    'Ironclax OS спроектирован как постоянная защита. Убедитесь, что вы готовы перед установкой: даже заводской сброс не вернёт устройство в прежнее состояние.',

  'footer.copyright': '© 2026 Ironclax OS · Проприетарное ПО и интерфейс.',
  'footer.terms': 'Условия',
  'footer.licensing': 'Лицензия',
};

export const messages: Record<Locale, Record<MessageKey, string>> = {
  en,
  ar,
  es,
  de,
  fr,
  it,
  ru,
};

export const LOCALES: Locale[] = ['en', 'ar', 'es', 'de', 'fr', 'it', 'ru'];

export function isLocale(value: unknown): value is Locale {
  return typeof value === 'string' && LOCALES.includes(value as Locale);
}

/** Best-effort initial locale: a saved choice, otherwise the browser language. */
export function initialLocale(): Locale {
  try {
    const saved = localStorage.getItem(LOCALE_STORAGE_KEY);
    if (isLocale(saved)) return saved;
  } catch (err) {
    if (typeof console !== 'undefined' && typeof console.warn === 'function') {
      console.warn('[i18n:initialLocale]', err instanceof Error ? err.message : String(err));
    }
  }
  const browser = typeof navigator === 'undefined' ? 'en' : navigator.language ?? 'en';
  const base = browser.toLowerCase().split(/[-_]/)[0];
  return isLocale(base) ? base : 'en';
}
