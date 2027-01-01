import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import vm from "node:vm";
import { webcrypto } from "node:crypto";

const source = await readFile("app/src/main/assets/index.html", "utf8");
const script = await readFile("app/src/main/assets/app.js", "utf8");
const css = await readFile("app/src/main/assets/app.css", "utf8");
const activitySource = await readFile("app/src/main/java/com/note/journal/MainActivity.java", "utf8");
const manifestSource = await readFile("app/src/main/AndroidManifest.xml", "utf8");
const filePathsSource = await readFile("app/src/main/res/xml/note_file_paths.xml", "utf8");
const gradleSource = await readFile("app/build.gradle", "utf8");
const rootGradleSource = await readFile("build.gradle", "utf8");
const workflowSource = await readFile(".github/workflows/build-android.yml", "utf8");
const launcherIcon = await readFile("app/src/main/res/drawable/ic_note_foreground.xml", "utf8");
const monochromeIcon = await readFile("app/src/main/res/drawable/ic_note_monochrome.xml", "utf8");
const nativeActivity = await readFile("app/src/main/java/com/note/journal/nativeapp/NativeNoteActivity.kt", "utf8");
const nativeDatabase = await readFile("app/src/main/java/com/note/journal/nativeapp/NativeDatabase.kt", "utf8");
const nativeViewModels = await readFile("app/src/main/java/com/note/journal/nativeapp/NativeViewModels.kt", "utf8");
const nativeBackup = await readFile("app/src/main/java/com/note/journal/nativeapp/NativeBackupManager.kt", "utf8");
const legacyImporter = await readFile("app/src/main/java/com/note/journal/nativeapp/LegacyDataImporter.kt", "utf8");
const nativePin = await readFile("app/src/main/java/com/note/journal/nativeapp/NativePinSecurity.kt", "utf8");
const nativeReminder = await readFile("app/src/main/java/com/note/journal/nativeapp/NativeReminderScheduler.kt", "utf8");
const reminderReceiver = await readFile("app/src/main/java/com/note/journal/ReminderReceiver.java", "utf8");
const ledgerOcr = await readFile("app/src/main/java/com/note/journal/nativeapp/LedgerOcrEngine.kt", "utf8");
const nativePdf = await readFile("app/src/main/java/com/note/journal/nativeapp/NativePdfExporter.kt", "utf8");
const nativeImages = await readFile("app/src/main/java/com/note/journal/nativeapp/NativeImageAttachments.kt", "utf8");
const nativeAudio = await readFile("app/src/main/java/com/note/journal/nativeapp/NativeAudioAttachments.kt", "utf8");
const nativeCsv = await readFile("app/src/main/java/com/note/journal/nativeapp/NativeSubscriberCsv.kt", "utf8");
assert.match(source, /href="app\.css"/, "HTML should load the external stylesheet");
assert.match(source, /src="app\.js"/, "HTML should load the external application script");
assert.doesNotMatch(source, /<script>[\s\S]*?<\/script>/, "application logic should not be embedded in HTML");
assert.match(css, /\.side-drawer/, "the stylesheet should include the side navigation");
assert.match(css, /\.side-drawer\{[^}]*inset-inline-start:0/, "the drawer should open from the language start edge");
function between(startText, endText) {
  const start = script.indexOf(startText);
  assert.notEqual(start, -1, `missing source section: ${startText}`);
  const end = script.indexOf(endText, start);
  assert.notEqual(end, -1, `missing source boundary: ${endText}`);
  return script.slice(start, end).trim();
}

const defaults = between("const defaults=", ";\nlet storageDb") + ";";
const normalizeData = between("function normalizeData(source){", "\nlet storageFailure");
const csvCell = between("function csvCell(value){", "\nfunction exportTasksCsv");
const backupHelpers = between("function bytesToBase64(bytes){", "\nfunction askBackupPassword");
const initStore = between("function initStore(){", "\nfunction syncNativeReminders");
assert.ok(initStore.indexOf("write.oncomplete") < initStore.indexOf("localStorage.removeItem('note.v1')"), "legacy data should only be deleted after the IndexedDB write completes");
assert.match(initStore, /write\.onabort=fail/);

const context = vm.createContext({
  console,
  Date,
  Math,
  JSON,
  Number,
  String,
  Array,
  Set,
  RegExp,
  Uint8Array,
  TextEncoder,
  TextDecoder,
  crypto: webcrypto,
  window: { NoteDevice: null, crypto: webcrypto },
  btoa: value => Buffer.from(value, "binary").toString("base64"),
  atob: value => Buffer.from(value, "base64").toString("binary")
});

vm.runInContext(
  `${defaults}
   ${normalizeData}
   ${csvCell}
   ${backupHelpers}
   globalThis.api = { normalizeData, csvCell, encryptBackupObject, decryptBackupObject };`,
  context,
  { timeout: 5000 }
);

const api = context.api;
const restored = api.normalizeData({
  version: 1,
  lang: "ar",
  notes: [
    { id: "note_a", title: "First", body: "Saved content", type: "notes" },
    { id: "note_a", title: "Second", body: "Another note", type: "journal" }
  ],
  notebooks: [{
    id: "book_a",
    title: "Work",
    pages: [{ id: "page_a", title: "Page 1", body: "Notebook content" }]
  }],
  subscribers: [{
    id: "sub_a",
    fullName: "Test subscriber",
    address: "Main Street",
    phone: "0590000000",
    amount: "12.349",
    accumulated: "25.50",
    status: "disconnected",
    required: "Replace meter and inspect wiring",
    notes: "Call before visiting; customer is available after 4 PM."
  }]
});

assert.equal(restored.notes.length, 2);
assert.equal(restored.accent, "#147762", "new installs should use the refreshed accent color");
assert.equal(api.normalizeData({ accent: "#176c5a" }).accent, "#147762", "the former default accent should migrate");
assert.equal(api.normalizeData({ accent: "#9a4f79" }).accent, "#9a4f79", "user-selected accent colors should be preserved");
assert.notEqual(restored.notes[0].id, restored.notes[1].id, "duplicate note IDs must be repaired");
assert.equal(restored.notes[0].body, "Saved content");
assert.equal(restored.notebooks[0].pages[0].body, "Notebook content");
assert.equal(restored.subscribers[0].fullName, "Test subscriber");
assert.equal(restored.subscribers[0].amount, 12.35, "currency values should be rounded to cents");
assert.equal(restored.subscribers[0].accumulated, 25.5);
assert.equal(restored.subscribers[0].status, "disconnected");
assert.equal(restored.subscribers[0].required, "Replace meter and inspect wiring");
assert.equal(restored.subscribers[0].notes, "Call before visiting; customer is available after 4 PM.");
const oldSubscriber = api.normalizeData({ subscribers: [{ id: "legacy_sub", fullName: "Legacy" }] }).subscribers[0];
assert.equal(oldSubscriber.required, "", "older subscriber records should migrate with an empty required field");
assert.equal(oldSubscriber.notes, "", "older subscriber records should migrate with empty notes");
const longSubscriber = api.normalizeData({ subscribers: [{ id: "long_sub", required: "r".repeat(1500), notes: "n".repeat(4500) }] }).subscribers[0];
assert.equal(longSubscriber.required.length, 1200);
assert.equal(longSubscriber.notes.length, 4000);

const invalid = api.normalizeData({
  notes: [{ id: "../bad id", title: 42, body: {}, type: "unknown" }],
  subscribers: [{ id: "sub_bad", fullName: "Bad", amount: -10, accumulated: "NaN", status: "unknown" }]
});
assert.equal(invalid.notes[0].type, "notes");
assert.equal(invalid.notes[0].title, "");
assert.equal(invalid.subscribers[0].amount, 0);
assert.equal(invalid.subscribers[0].accumulated, 0);
const signedArrears = api.normalizeData({ subscribers: [{ id: "signed_sub", fullName: "Signed", amount: "31.50", accumulated: "-0.17" }] }).subscribers[0];
assert.equal(signedArrears.amount, 31.5);
assert.equal(signedArrears.accumulated, -0.17, "negative arrears from printed ledgers must be preserved");
assert.equal(invalid.subscribers[0].status, "active");
assert.equal(invalid.notebooks.length, 0);

assert.match(source, /Content-Security-Policy.*connect-src/);
assert.match(script, /function openDrawer/);
assert.match(script, /data\.subscribers\.unshift\(\{id:makeId\(\),\.\.\.c,notes:'',created:now,updated:now\}\);/);
assert.match(activitySource, /setSafeBrowsingEnabled/);
assert.match(activitySource, /setAllowFileAccess/);
assert.match(activitySource, /setBlockNetworkLoads/);
assert.match(manifestSource, /android:usesCleartextTraffic/);
assert.match(manifestSource, /android:allowBackup/);
assert.match(script, /id="subscriberRequired"/);
assert.match(script, /id="subscriberNotes"/);
assert.match(script, /c\.required,c\.notes/);
assert.match(rootGradleSource, /id 'com\.android\.application' version '8\.10\.1'/);
assert.match(gradleSource, /compileSdk 36/);
assert.match(gradleSource, /versionCode 4/);
assert.match(gradleSource, /versionName '1\.3\.0'/);
assert.match(workflowSource, /platforms;android-36/);
assert.match(workflowSource, /gradle-version: '8\.11\.1'/);
assert.match(workflowSource, /build-tools\/36\.0\.0\/apksigner/);
assert.match(gradleSource, /androidx\.room:room-runtime:2\.8\.5/);
assert.match(gradleSource, /androidx\.room:room-ktx:2\.8\.5/);
assert.match(gradleSource, /androidx\.room:room-compiler:2\.8\.5/);
assert.match(gradleSource, /tesseract4android:4\.9\.0/);
assert.match(gradleSource, /downloadArabicOcrModel/);
assert.match(gradleSource, /tessdata\/\$\{code\}\.traineddata/);
assert.match(gradleSource, /ara: \[minBytes:/);
assert.match(gradleSource, /eng: \[minBytes:/);
assert.match(manifestSource, /androidx\.core\.content\.FileProvider/);
assert.match(manifestSource, /note_file_paths/);
assert.ok(filePathsSource.includes("subscriber-scans/"));
assert.match(manifestSource, /android\.hardware\.camera/);
assert.doesNotMatch(manifestSource, /android\.permission\.INTERNET/);
assert.match(activitySource, /Intent\.ACTION_DIAL/);
assert.match(activitySource, /captureSubscriberScan/);
assert.match(activitySource, /pickSubscriberScan/);
assert.match(activitySource, /new TessBaseAPI\(\)/);
assert.match(activitySource, /tess\.getUTF8Text\(\)/);
assert.match(activitySource, /tess\.getHOCRText\(0\)/);
assert.match(activitySource, /tess\.init\(root\.getAbsolutePath\(\), "ara\+eng"\)/);
assert.match(activitySource, /removeBluePenInk\(bitmap\)/);
assert.match(activitySource, /private void removeBluePenInk\(Bitmap bitmap\)/);
assert.match(activitySource, /TessBaseAPI\.PageSegMode\.PSM_SINGLE_BLOCK/);
assert.match(activitySource, /bitmap\.getHeight\(\) > bitmap\.getWidth\(\) \* 1\.08f/);
assert.match(activitySource, /REQ_SUBSCRIBER_CAMERA/);
assert.match(activitySource, /REQ_SUBSCRIBER_SCAN/);
assert.match(script, /function dialSubscriber\(/);
assert.match(script, /function parseSubscriberOcrText\(/);
assert.match(script, /window\.onSubscriberOcrResult/);
assert.match(script, /function addSubscriberOcrCandidates\(/);
assert.match(script, /data\.subscribers\.unshift\(\{id:makeId\(\),\.\.\.c,notes:'',created:now,updated:now\}\)/);
assert.match(script, /id="ocrRequired\x27\+i/);
assert.match(script, /c\.accumulated=validMoney\(c\.accumulated,true\)/);
assert.match(script, /if\(source\.indexOf\(\x27ocrx_word\x27\)!==-1\)return \[\]/);
assert.match(script, /subscriber-grid/);
assert.match(script, /function captureSubscriberScan\(/);
assert.match(script, /function pickSubscriberScan\(/);
assert.match(script, /existingPhones/);
assert.match(css, /\.subscriber-card/);
assert.match(css, /\.ocr-review-panel/);
assert.match(css, /max-height:calc\(100dvh/);
assert.ok(gradleSource.includes("applicationId 'com.note.journal'"), "the package ID must remain stable for upgrades");
assert.match(workflowSource, /NOTE_KEYSTORE_BASE64/);
assert.match(workflowSource, /apksigner.*verify.*print-certs/);
assert.doesNotMatch(workflowSource, /note-stable-debug-signing-v1/);
assert.match(launcherIcon, /#FFF1D2/);
assert.match(launcherIcon, /#0C6A49/);
assert.match(monochromeIcon, /<vector/);


const westernDigitsSource = between("function westernDigits(value){", "\nfunction parseSubscriberOcrText");
const parseOcrSource = between("function parseSubscriberOcrText(raw){", "\nfunction closeSubscriberOcrReview");
const ocrContext = vm.createContext({ String, Number, RegExp, Math });
vm.runInContext(westernDigitsSource + "\n" + parseOcrSource + "\nglobalThis.ocr = { westernDigits, normalizeSubscriberPhone, parseSubscriberOcrText };", ocrContext, { timeout: 5000 });
assert.equal(ocrContext.ocr.westernDigits("٠١٢۳۴۵٦٧٨٩"), "0123456789", "Arabic and Persian digits should normalize");
assert.equal(ocrContext.ocr.normalizeSubscriberPhone("597848186"), "0597848186", "nine-digit ledger mobiles should regain their leading zero");
assert.equal(ocrContext.ocr.normalizeSubscriberPhone("+970 59 784 8186"), "0597848186", "country-prefixed mobiles should normalize to the local form");
const dialSource = between("function dialSubscriber(id){", "\nfunction captureSubscriberScan");
const dialCalls = [];
const dialBridge = { dialNumber: value => dialCalls.push(value) };
const dialContext = vm.createContext({
  data: { subscribers: [{ id: "sub_dial", phone: "٥٩٧ ٨٤٨ ١٨٦" }] },
  String,
  NoteDevice: dialBridge,
  window: { NoteDevice: dialBridge }
});
vm.runInContext(dialSource + "\n" + westernDigitsSource + "\nglobalThis.runDial = dialSubscriber;", dialContext, { timeout: 5000 });
dialContext.runDial("sub_dial");
assert.equal(dialCalls[0], "0597848186", "dialer should restore the leading zero from nine-digit ledger mobiles");
const ocrRows = ocrContext.ocr.parseSubscriberOcrText("أحمد علي ٠٥٩١٢٣٤٥٦٧ ١٢٠ ٣٠");
assert.equal(ocrRows.length, 1);
assert.equal(ocrRows[0].fullName, "أحمد علي");
assert.equal(ocrRows[0].phone, "0591234567");
assert.equal(ocrRows[0].amount, "120");
assert.equal(ocrRows[0].accumulated, "30");
assert.equal(ocrRows[0].include, true);
const scannedColumns = ocrContext.ocr.parseSubscriberOcrText("سعاد حسن    ٠٥٩ ١٢٣ ٤٥٦٧    نابلس    ٧٥    ١٢٥    مفصول");
assert.equal(scannedColumns.length, 1);
assert.equal(scannedColumns[0].fullName, "سعاد حسن");
assert.equal(scannedColumns[0].phone, "0591234567");
assert.equal(scannedColumns[0].address, "نابلس");
assert.equal(scannedColumns[0].amount, "75");
assert.equal(scannedColumns[0].accumulated, "125");
assert.equal(scannedColumns[0].status, "disconnected");
const singleLineStatus = ocrContext.ocr.parseSubscriberOcrText("محمود يوسف 0591234567 50 80 مفصول");
assert.equal(singleLineStatus[0].fullName, "محمود يوسف");
assert.equal(singleLineStatus[0].status, "disconnected");

const hocrWord = (value, left, top, width = 55, confidence = 95) =>
  "<span class='ocrx_word' title='bbox " + left + " " + top + " " + (left + width) + " " + (top + 18) + "; x_wconf " + confidence + "'>" + value + "</span>";
const hocrHeader = [
  hocrWord("ملاحظات", 60, 50, 80),
  hocrWord("المطلوب", 260, 55, 80),
  hocrWord("المبلغ", 460, 60, 80),
  hocrWord("المتأخرات", 650, 65, 110),
  hocrWord("المنطقة", 850, 70, 80),
  hocrWord("الجوال", 1000, 75, 120),
  hocrWord("الاسم", 1250, 80, 80)
].join("");
const hocrRows = [
  hocrWord("ملاحظة_بخط_اليد", 60, 110, 100, 96),
  hocrWord("31.54", 260, 110),
  hocrWord("31.50", 460, 115),
  hocrWord("0.04", 650, 120),
  hocrWord("N3", 850, 125),
  hocrWord("0591234567", 1000, 130, 100),
  hocrWord("أحمد", 1280, 135, 55),
  hocrWord("علي", 1190, 135, 35),
  hocrWord("خربشة_قلم", 60, 160, 100, 96),
  hocrWord("123.72", 260, 160),
  hocrWord("22.50", 460, 165),
  hocrWord("-0.17", 650, 170),
  hocrWord("N4", 850, 175),
  hocrWord("0561234567", 1000, 180, 100),
  hocrWord("سعاد", 1280, 185, 55),
  hocrWord("حسن", 1190, 185, 35)
].join("");
const ledgerHocr = "<div class='ocr_page' title='image \"ledger.jpg\"; bbox 0 0 1500 1200; ppageno 0'>" + hocrHeader + hocrRows + "</div>";
const tableRows = ocrContext.ocr.parseSubscriberOcrText(ledgerHocr);
assert.equal(tableRows.length, 2, "each printed table row should become one subscriber");
assert.equal(tableRows[0].fullName, "أحمد علي");
assert.equal(tableRows[0].phone, "0591234567");
assert.equal(tableRows[0].address, "N3");
assert.equal(tableRows[0].accumulated, "0.04");
assert.equal(tableRows[0].amount, "31.5");
assert.equal(tableRows[0].required, "31.54");
assert.equal(tableRows[0].include, true);
assert.equal(tableRows[1].accumulated, "-0.17", "negative arrears should be read without clamping");
assert.equal(tableRows[1].required, "123.72");
assert.ok(!tableRows[0].raw.includes("ملاحظة_بخط_اليد"), "handwritten notes column must not enter imported row data");
assert.ok(!tableRows[1].raw.includes("خربشة_قلم"), "pen scribbles must be excluded from imported row data");
const headerWithoutNotes = [
  hocrWord("المطلوب", 260, 50, 80), hocrWord("المبلغ", 460, 50, 80),
  hocrWord("المتأخرات", 650, 50, 110), hocrWord("المنطقة", 850, 50, 80),
  hocrWord("الجوال", 1000, 50, 120), hocrWord("الاسم", 1250, 50, 80)
].join("");
const rowWithoutNotes = [
  hocrWord("رقم_مكتوب_بالقلم", 60, 110, 120, 99), hocrWord("31.54", 260, 110),
  hocrWord("31.50", 460, 110), hocrWord("0.04", 650, 110),
  hocrWord("N3", 850, 110), hocrWord("0591234567", 1000, 110, 100),
  hocrWord("علي", 1190, 110, 35), hocrWord("أحمد", 1280, 110, 55)
].join("");
const hocrWithoutNotesHeader = "<div class='ocr_page' title='image ledger.jpg; bbox 0 0 1500 1200; ppageno 0'>" + headerWithoutNotes + rowWithoutNotes + "</div>";
const rowWithMissingNotesHeading = ocrContext.ocr.parseSubscriberOcrText(hocrWithoutNotesHeader);
assert.equal(rowWithMissingNotesHeading.length, 1);
assert.equal(rowWithMissingNotesHeading[0].fullName, "أحمد علي");
assert.ok(!rowWithMissingNotesHeading[0].raw.includes("رقم_مكتوب_بالقلم"), "unlabelled left notes column should be excluded too");
const partialRowHocr = "<div class='ocr_page' title='image ledger.jpg; bbox 0 0 1500 1200; ppageno 0'>" + hocrHeader + [
  hocrWord("31.54", 260, 110), hocrWord("31.50", 460, 110),
  hocrWord("-0.17", 650, 110), hocrWord("N4", 850, 110),
  hocrWord("أحمد", 1280, 110, 55), hocrWord("علي", 1190, 110, 35)
].join("") + "</div>";
const partialRow = ocrContext.ocr.parseSubscriberOcrText(partialRowHocr);
assert.equal(partialRow.length, 1, "a row with a misread phone must stay available for correction");
assert.equal(partialRow[0].phone, "");
assert.equal(partialRow[0].include, false, "incomplete ledger rows should not be preselected");
assert.equal(partialRow[0].accumulated, "-0.17");

assert.equal(api.csvCell("plain"), '"plain"');
assert.equal(api.csvCell('a "quote"'), '"a ""quote"""');
assert.equal(api.csvCell("=1+1"), '"\'=1+1"', "CSV formulas should be neutralized");

const payload = {
  notes: [{ id: "safe_note", body: "Sensitive test content" }],
  notebooks: [{ id: "safe_book" }],
  subscribers: [{ id: "safe_subscriber", accumulated: 99, required: "Replace meter", notes: "Call before visiting" }]
};
const encrypted = await api.encryptBackupObject(payload, "correct horse battery staple");
assert.equal(encrypted.format, "note-encrypted-backup");
assert.equal(encrypted.cipher, "AES-256-GCM");
const decrypted = await api.decryptBackupObject(encrypted, "correct horse battery staple");
assert.deepEqual(JSON.parse(JSON.stringify(decrypted)), payload);
assert.equal(decrypted.subscribers[0].required, "Replace meter", "required-work fields should survive encrypted backups");
assert.equal(decrypted.subscribers[0].notes, "Call before visiting", "subscriber notes should survive encrypted backups");
assert.match(script, /subscriberDraft\.required=document\.getElementById/);
assert.match(script, /subscriberDraft\.notes=document\.getElementById/);
assert.match(script, /\x27Required\x27,\x27Notes\x27/);
await assert.rejects(
  () => api.decryptBackupObject(encrypted, "incorrect password"),
);

// Native Android migration regression checks.
assert.match(manifestSource, /android:name="\.nativeapp\.NativeNoteActivity"[\s\S]*?android:exported="true"/);
assert.match(manifestSource, /android:name="\.MainActivity"[\s\S]*?android:exported="false"/);
assert.match(manifestSource, /android\.intent\.action\.MAIN/);
assert.match(nativeActivity, /private fun NativeNoteRoot\(/);
assert.match(nativeActivity, /private fun NativeSubscribersScreen\(/);
assert.match(nativeActivity, /private fun NativeNotesScreen\(/);
assert.match(nativeActivity, /private fun NativeNotebooksScreen\(/);
assert.match(nativeActivity, /private fun NativeCalendarScreen\(/);
assert.match(nativeActivity, /onOpenNote = \{ requestedNoteId\.value = it \}/);
assert.match(nativeActivity, /NativeTab\.CALENDAR -> NativeCalendarScreen\(notesVm\) \{ noteId ->[\s\S]*?onOpenNote\(noteId\)/);
assert.match(nativeActivity, /subscriber\.required\.isNotBlank\(\)/);
assert.match(nativeActivity, /subscriber\.notes\.isNotBlank\(\)/);
assert.match(nativeActivity, /normalizeLocalPhone\(phone\.trim\(\)\)/);
assert.match(nativeActivity, /NativeSubscriberCsv\.create\(records\)/);
assert.match(nativeActivity, /LedgerOcrEngine\(context\)\.scan\(uri\)/);
assert.match(nativeActivity, /imagesJson = NativeImageAttachments\.encode\(attachedImages\)/);
assert.match(nativeActivity, /audioJson = NativeAudioAttachments\.encode\(attachedAudio\)/);
assert.match(nativeActivity, /NativePdfExporter\.exportText/);
assert.match(nativeActivity, /تصدير الملاحظة PDF/);
assert.match(nativeActivity, /تصدير الدفتر PDF/);
assert.match(nativeActivity, /NativeReminderScheduler\.schedule/);
assert.match(nativeActivity, /rememberLauncherForActivityResult\(ActivityResultContracts\.RequestPermission\(\)\)/);
assert.match(nativeActivity, /LegacyDataImporter\.isAutomaticAttempted\(context\)/);
assert.match(nativeActivity, /NativeBackupManager\.restoreEncryptedBackup/);
assert.match(nativeActivity, /onChangePin/);
assert.match(nativeDatabase, /net\.zetetic\.database\.sqlcipher\.SupportOpenHelperFactory/);
assert.match(nativeDatabase, /System\.loadLibrary\("sqlcipher"\)/);
assert.match(nativeDatabase, /AndroidKeyStore/);
assert.match(nativeDatabase, /entities = \[SubscriberEntity::class, NoteEntity::class, NotebookEntity::class\]/);
assert.match(nativeViewModels, /class NativeSubscribersViewModel/);
assert.match(nativeViewModels, /class NativeNotesViewModel/);
assert.match(nativeViewModels, /class NativeNotebooksViewModel/);
assert.match(nativeBackup, /PBKDF2-SHA256/);
assert.match(nativeBackup, /AES-256-GCM/);
assert.match(nativeBackup, /database\.withTransaction/);
assert.match(nativeBackup, /root\.has\("notes"\)/, "valid empty backup files remain restorable");
assert.match(legacyImporter, /note_local_data_aes_gcm/);
assert.match(legacyImporter, /LEGACY_DATA_KEY_ALIAS = "note_local_data_aes_gcm"/);
assert.match(legacyImporter, /database\.withTransaction/);
assert.match(legacyImporter, /reminderAt = item\.time\("reminder", 0L\)/);
assert.match(nativePin, /PBKDF2WithHmacSHA256/);
assert.match(nativePin, /120_000/);
assert.match(nativePin, /MessageDigest\.isEqual/);
assert.match(nativeReminder, /AlarmManager\.RTC_WAKEUP/);
assert.match(reminderReceiver, /NativeNoteActivity::class/ === undefined ? /NativeNoteActivity/ : /NativeNoteActivity/);
assert.match(ledgerOcr, /TessBaseAPI/);
assert.match(ledgerOcr, /getHOCRText\(0\)/);
assert.match(ledgerOcr, /parseLedgerTable/);
assert.match(nativePdf, /TextDirectionHeuristics\.FIRSTSTRONG_RTL/);
assert.match(nativePdf, /PdfDocument/);
assert.match(nativeImages, /ExifInterface/);
assert.match(nativeImages, /MAX_IMAGES/);
assert.match(nativeAudio, /MediaRecorder\.AudioEncoder\.AAC/);
assert.match(nativeAudio, /MAX_AUDIO_ITEMS/);
assert.match(nativeCsv, /الاسم الكامل/);
assert.match(nativeCsv, /ملاحظات/);
assert.match(workflowSource, /NOTE_KEYSTORE_BASE64/);

console.log("UI data normalization, CSV safety, and encrypted-backup tests passed.");
