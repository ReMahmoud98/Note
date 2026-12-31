const app=document.getElementById('app');
const defaults={version:3,lang:'ar',dark:false,fontSize:16,accent:'#147762',sort:'new',notes:[],notebooks:[],subscribers:[]};
let storageDb=null,storageReady=false,saveTimer=null;
function normalizeData(source){
 let d=Object.assign({},defaults,source&&typeof source==='object'?source:{});
 d.lang=d.lang==='en'?'en':'ar';d.dark=!!d.dark;
 d.fontSize=[14,15,16,17,18,19,20].includes(Number(d.fontSize))?Number(d.fontSize):16;
 d.accent=/^#[0-9a-f]{6}$/i.test(d.accent||'')&&String(d.accent).toLowerCase()!=='#176c5a'?d.accent:defaults.accent;
 d.sort=['new','old','az'].includes(d.sort)?d.sort:'new';d.version=3;
 const uniqueIds=new Set();
 d.notes=(Array.isArray(d.notes)?d.notes:[]).filter(n=>n&&typeof n==='object').slice(0,5000).map(n=>{
  let item=Object.assign({id:'',title:'',body:'',tag:'',type:'notes',tasks:[],images:[],audio:[],fav:false,pin:false,archived:false,deleted:false,priority:'normal',repeat:'none',created:Date.now(),updated:Date.now(),reminder:0,color:'',locked:false},n);
  item.id=typeof item.id==='string'&&/^[A-Za-z0-9_-]{1,80}$/.test(item.id)?item.id:Date.now().toString(36)+Math.random().toString(36).slice(2,8);while(uniqueIds.has(item.id))item.id=Date.now().toString(36)+Math.random().toString(36).slice(2,10);uniqueIds.add(item.id);
  item.title=typeof item.title==='string'?item.title.slice(0,300):'';item.body=typeof item.body==='string'?item.body.slice(0,250000):'';item.tag=typeof item.tag==='string'?item.tag.slice(0,100):'';
  item.type=['notes','journal','tasks'].includes(item.type)?item.type:'notes';item.priority=['low','normal','high'].includes(item.priority)?item.priority:'normal';item.repeat=['daily','weekly','monthly'].includes(item.repeat)?item.repeat:'none';
  item.tasks=(Array.isArray(item.tasks)?item.tasks:[]).filter(x=>x&&typeof x.text==='string').slice(0,500).map(x=>({text:x.text.slice(0,1000),done:!!x.done}));
  item.images=(Array.isArray(item.images)?item.images:[]).filter(x=>typeof x==='string'&&x.length<=7.2*1024*1024&&/^data:image\/(?:jpeg|png|webp|gif);base64,[A-Za-z0-9+/=]+$/.test(x)).slice(0,8);
  item.audio=(Array.isArray(item.audio)?item.audio:[]).filter(x=>typeof x==='string'&&x.length<=5.8*1024*1024&&/^data:audio\/(?:mp4|mpeg|ogg|wav);base64,[A-Za-z0-9+/=]+$/.test(x)).slice(0,4);
  item.fav=!!item.fav;item.pin=!!item.pin;item.archived=!!item.archived;item.deleted=!!item.deleted;item.locked=!!item.locked&&!!(window.NoteDevice&&NoteDevice.hasPin&&NoteDevice.hasPin());
  const maxDate=8640000000000000;const updated=Number(item.updated),created=Number(item.created),reminder=Number(item.reminder);item.updated=Number.isFinite(updated)&&updated>=0&&updated<=maxDate?updated:Date.now();item.created=Number.isFinite(created)&&created>=0&&created<=maxDate?created:item.updated;item.reminder=Number.isFinite(reminder)&&reminder>0&&reminder<=maxDate?reminder:0;
  item.color=/^#[0-9a-f]{6}$/i.test(item.color||'')?item.color:'';return item;
 });
 const cleanId=(value)=>typeof value==='string'&&/^[A-Za-z0-9_-]{1,80}$/.test(value)?value:'';
 const notebookIds=new Set();
 d.notebooks=(Array.isArray(d.notebooks)?d.notebooks:[]).filter(x=>x&&typeof x==='object').slice(0,500).map(book=>{
  let b=Object.assign({id:'',title:'',created:Date.now(),updated:Date.now(),pages:[]},book);
  b.id=cleanId(b.id)||Date.now().toString(36)+Math.random().toString(36).slice(2,8);
  while(notebookIds.has(b.id))b.id=Date.now().toString(36)+Math.random().toString(36).slice(2,10);
  notebookIds.add(b.id);b.title=typeof b.title==='string'?b.title.slice(0,160):'';
  b.created=Number.isFinite(Number(b.created))&&Number(b.created)>0?Number(b.created):Date.now();
  b.updated=Number.isFinite(Number(b.updated))&&Number(b.updated)>0?Number(b.updated):b.created;
  const pageIds=new Set();
  b.pages=(Array.isArray(b.pages)?b.pages:[]).filter(p=>p&&typeof p==='object').slice(0,1000).map(page=>{
   let p=Object.assign({id:'',title:'',body:'',created:Date.now(),updated:Date.now()},page);
   p.id=cleanId(p.id)||Date.now().toString(36)+Math.random().toString(36).slice(2,8);
   while(pageIds.has(p.id))p.id=Date.now().toString(36)+Math.random().toString(36).slice(2,10);
   pageIds.add(p.id);p.title=typeof p.title==='string'?p.title.slice(0,160):'';
   p.body=typeof p.body==='string'?p.body.slice(0,250000):'';
   p.created=Number.isFinite(Number(p.created))&&Number(p.created)>0?Number(p.created):Date.now();
   p.updated=Number.isFinite(Number(p.updated))&&Number(p.updated)>0?Number(p.updated):p.created;
   return p;
  });
  if(!b.pages.length){let now=Date.now();b.pages=[{id:now.toString(36)+Math.random().toString(36).slice(2,8),title:'',body:'',created:now,updated:now}]}
  return b;
 });
 const subscriberIds=new Set();
 d.subscribers=(Array.isArray(d.subscribers)?d.subscribers:[]).filter(x=>x&&typeof x==='object').slice(0,10000).map(record=>{
  let c=Object.assign({id:'',fullName:'',address:'',phone:'',amount:0,accumulated:0,status:'active',required:'',notes:'',created:Date.now(),updated:Date.now()},record);
  c.id=cleanId(c.id)||Date.now().toString(36)+Math.random().toString(36).slice(2,8);
  while(subscriberIds.has(c.id))c.id=Date.now().toString(36)+Math.random().toString(36).slice(2,10);
  subscriberIds.add(c.id);
  c.fullName=typeof c.fullName==='string'?c.fullName.slice(0,160):'';
  c.address=typeof c.address==='string'?c.address.slice(0,500):'';
  c.phone=typeof c.phone==='string'?c.phone.slice(0,60):'';
  c.required=typeof c.required==='string'?c.required.slice(0,1200):'';
  c.notes=typeof c.notes==='string'?c.notes.slice(0,4000):'';
  const validMoney=(v,allowNegative=false)=>{let n=Number(v);return Number.isFinite(n)&&(allowNegative||n>=0)&&Math.abs(n)<=1000000000000?Math.round(n*100)/100:0};
  c.amount=validMoney(c.amount);c.accumulated=validMoney(c.accumulated,true);
  c.status=c.status==='disconnected'?'disconnected':'active';
  c.created=Number.isFinite(Number(c.created))&&Number(c.created)>0?Number(c.created):Date.now();
  c.updated=Number.isFinite(Number(c.updated))&&Number(c.updated)>0?Number(c.updated):c.created;
  return c;
 });
 return d;
}
let storageFailure=false;
let data=normalizeData(defaults);
let legacyCacheRaw=null;
try{legacyCacheRaw=localStorage.getItem('note.v1')}catch(e){}
if(legacyCacheRaw){
 try{
  const cached=JSON.parse(legacyCacheRaw);
  if(cached&&cached.sealed===true){
   const plain=window.NoteDevice&&NoteDevice.decryptData?NoteDevice.decryptData(cached.payload):null;
   if(!plain)storageFailure=true;else data=normalizeData(JSON.parse(plain));
  }else data=normalizeData(cached);
 }catch(e){storageFailure=true}
}
let view='home',filter='all',search='',draft=null,recording=false,calCursor=new Date(),unlocked=!(window.NoteDevice&&NoteDevice.hasPin&&NoteDevice.hasPin());
let activeNotebookId=null,activeNotebookPageId=null,bookSaveTimer=null,subscriberDraft=null,subscriberFilter='all',subscriberSearch='';
let subscriberOcrCandidates=[];
const words={
ar:{app:'نوتة',subtitle:'مساحة آمنة لأفكارك ومذكراتك',all:'الكل',pinned:'المثبتة',notes:'ملاحظات',journal:'يومياتي',tasks:'مهام',fav:'المفضلة',archive:'الأرشيف',trash:'المحذوفات',new:'ملاحظة جديدة',search:'ابحث في العناوين والمحتوى والتصنيفات',settings:'الإعدادات',empty:'لا توجد ملاحظات هنا',start:'ابدأ بإنشاء ملاحظة جديدة',back:'رجوع',title:'العنوان',body:'اكتب أفكارك هنا...',type:'النوع',tag:'التصنيف أو المجلد',pin:'تثبيت',unpin:'إلغاء التثبيت',favorite:'إضافة للمفضلة',unfavorite:'إزالة من المفضلة',del:'حذف',restore:'استعادة',erase:'حذف نهائي',confirm:'هل تريد المتابعة؟',share:'مشاركة',dark:'الوضع الداكن',language:'اللغة',addTask:'إضافة مهمة',task:'اكتب المهمة',saved:'تم الحفظ',saving:'جارٍ الحفظ...',move:'أرشفة',unarchive:'إلغاء الأرشفة',backup:'تصدير نسخة احتياطية',exportAll:'تصدير كل الملاحظات',exportTasksCsv:'تصدير المهام CSV',printAll:'طباعة كل الملاحظات PDF',import:'استيراد نسخة',importWarn:'سيتم استبدال البيانات الحالية. متابعة؟',invalid:'ملف النسخة الاحتياطية غير صالح',untitled:'بدون عنوان',priority:'الأولوية',normal:'عادية',high:'عالية',low:'منخفضة',cancel:'إلغاء',sort:'ترتيب',newest:'الأحدث أولاً',oldest:'الأقدم أولاً',az:'العنوان أبجدياً',reminder:'التذكير',setReminder:'حفظ التذكير',noReminder:'لا يوجد تذكير',past:'اختر وقتاً في المستقبل',attachments:'المرفقات',addPhoto:'إضافة صورة',record:'تسجيل صوتي',stop:'إيقاف التسجيل',repeat:'التكرار',noRepeat:'بدون تكرار',daily:'يومياً',weekly:'أسبوعياً',monthly:'شهرياً',audioReady:'تم حفظ التسجيل',pdf:'تصدير PDF / طباعة',duplicate:'نسخ الملاحظة',color:'لون الملاحظة',security:'الخصوصية والأمان',storageTitle:'تعذّر فتح التخزين المحلي',storageProblem:'تعذّر تشفير أو حفظ البيانات. أعد المحاولة أو استعد نسخة احتياطية.',storageLimit:'وصلت الملاحظات والمرفقات إلى الحد الآمن للتخزين. احذف بعض الملفات أو صدّر نسخة احتياطية.',attachmentsLimit:'بلغت الحد الأقصى للمرفقات في هذه الملاحظة.',storageHelp:'تعذّر فك تشفير قاعدة البيانات. لم يتم استبدال بياناتك. استعد نسخة JSON احتياطية للمتابعة.',sharedNote:'ملاحظة مشتركة',sharedImages:'صور مشتركة',backupPassTitle:'تشفير النسخة الاحتياطية',backupPassTitleImport:'أدخل كلمة مرور النسخة الاحتياطية',backupPassLabel:'كلمة مرور النسخة',backupPassConfirm:'تأكيد كلمة المرور',backupPassMin:'استخدم كلمة مرور من 10 أحرف على الأقل.',backupPassMismatch:'كلمتا المرور غير متطابقتين.',backupWrongPassword:'كلمة المرور غير صحيحة أو الملف تالف.',cryptoUnavailable:'التشفير غير مدعوم على هذا الجهاز.',restoreBackup:'استعادة نسخة احتياطية',storageFileBad:'ملف النسخة الاحتياطية غير صالح.',pinCode:'رمز قفل التطبيق',lockNote:'قفل الملاحظة',unlockNote:'إلغاء قفل الملاحظة',lockedPreview:'ملاحظة مقفلة — أدخل الرمز لعرض المحتوى',notePinTitle:'هذه الملاحظة مقفلة',currentPin:'الرمز الحالي',confirmPin:'تأكيد الرمز الجديد',pinSet:'تعيين أو تغيير الرمز',pinRemove:'إزالة رمز القفل',pinHint:'اختر رمزاً من 4 إلى 12 رقماً. سيُطلب عند فتح التطبيق.',pinEnter:'أدخل رمز القفل',forgotPin:'نسيت الرمز؟ استعادة نسخة احتياطية',forgotPinWarn:'ستُستبدل الملاحظات الحالية بمحتوى النسخة الاحتياطية المشفّرة، وسيُزال رمز التطبيق بعد نجاح الاستعادة. يلزم ملف مشفّر وكلمة مروره. هل تريد المتابعة؟',pinRecoveryFailed:'تم استيراد النسخة، لكن تعذّر إزالة رمز التطبيق. استخدم البصمة إن كانت مفعّلة أو أعد المحاولة.',biometric:'استخدام البصمة أو قفل الجهاز',biometricUnavailable:'تعذر استخدام البصمة أو قفل الجهاز على هذا الجهاز',accentLabel:'لون التطبيق',pinWrong:'الرمز غير صحيح',pinOk:'تم تفعيل رمز القفل',pinOff:'تمت إزالة رمز القفل',searchResults:'نتائج البحث',calendar:'التقويم',monthNotes:'ملاحظات هذا الشهر',weekdays:'أيام الأسبوع',today:'اليوم',notesOnDate:'ملاحظات هذا اليوم',stats:'ملخص ملاحظاتك',total:'الإجمالي',completed:'المهام المنجزة',active:'النشطة',today:'اليوم',created:'تاريخ الإنشاء',updated:'آخر تعديل',due:'موعد التذكير',remove:'إزالة',format:'تنسيق',bold:'عريض',list:'قائمة',quote:'اقتباس',dictate:'إملاء صوتي',draw:'رسم باللمس',clearDrawing:'مسح الرسم',saveDrawing:'حفظ الرسم',fontSize:'حجم الخط',exportText:'تصدير نص',noTasks:'لا توجد مهام بعد',reminderSaved:'تم ضبط التذكير على الجهاز',reminderOff:'تم إلغاء التذكير',notification:'السماح بالإشعارات مطلوب لظهور التذكير',permissionDenied:'لم يتم السماح بالإشعارات؛ احفظ التذكير وفعّل الإشعارات من إعدادات الجهاز.',recording:'جارٍ التسجيل...',addAudio:'إضافة تسجيل',clearTrash:'إفراغ سلة المحذوفات',trashAsk:'حذف كل العناصر نهائياً؟',lockNow:'قفل التطبيق الآن',chooseColor:'اختر اللون',noCategory:'بدون تصنيف',tasksProgress:'تقدم المهام',imagePreview:'معاينة الصورة',error:'تعذر إتمام العملية',notesCount:'ملاحظة',taskCount:'مهمة',templates:'ابدأ من قالب',reminders:'التذكيرات القادمة',blankTemplate:'ملاحظة فارغة',dailyTemplate:'يوميات يومية',meetingTemplate:'محضر اجتماع',studyTemplate:'ملاحظات دراسة',ideasTemplate:'دفتر أفكار',tasksTemplate:'قائمة مهام',biometricUnavailable:'تعذر استخدام البصمة أو قفل الجهاز',accentLabel:'لون التطبيق',notebookName:'اسم الدفتر',notebooks:'دفاتري',notebook:'دفتر',createNotebook:'دفتر جديد',notebookHint:'أنشئ دفاتر متعددة، واكتب داخل كل دفتر صفحات مرتبة مثل الدفتر الورقي.',noNotebooks:'لا توجد دفاتر بعد',pages:'الصفحات',newPage:'صفحة جديدة',pageTitle:'عنوان الصفحة',deletePage:'حذف الصفحة',deleteNotebook:'حذف الدفتر',exportNotebook:'تصدير الدفتر',printNotebook:'طباعة الدفتر PDF',pagePlaceholder:'ابدأ الكتابة في هذه الصفحة...',subscriberTitle:'سجل المشتركين',subscribers:'المشتركون',subscriberHint:'اعرض بيانات كل مشترك وحالته ومبالغه في بطاقة مرتبة وسهلة القراءة على الهاتف.',addSubscriber:'إضافة مشترك',fullName:'الاسم الكامل',address:'العنوان',phone:'رقم الجوال',amount:'المبلغ',accumulated:'المتراكم',status:'الحالة',powerStatus:'حالة الكهرباء',activeStatus:'فعال',disconnected:'مفصول',disconnectAction:'فصل',activateAction:'تفعيل',allStatuses:'الكل',searchSubscribers:'ابحث بالاسم أو العنوان أو رقم الجوال',noSubscribers:'لا يوجد مشتركون في السجل بعد.',edit:'تعديل',save:'حفظ',totalSubscribers:'عدد المشتركين',totalAccumulated:'إجمالي المتراكم',exportSubscribers:'تصدير سجل المشتركين CSV',requiredName:'يرجى إدخال اسم المشترك.',invalidAmount:'أدخل مبلغاً صحيحاً غير سالب.',deleteSubscriberAsk:'هل تريد حذف بيانات هذا المشترك؟',createdBook:'دفتر جديد',newPageName:'صفحة جديدة',lastPageClear:'هذا آخر صفحة في الدفتر. سيتم تفريغ محتواها بدلاً من حذفها. متابعة؟',noCurrency:'القيم المالية دون تحديد عملة.',requiredItems:'المطلوب',requiredItemsHint:'اكتب المستلزمات أو الأعمال المطلوبة لهذا المشترك...',subscriberNotes:'ملاحظات',subscriberNotesHint:'أضف تفاصيل أو ملاحظات خاصة بالمشترك...',captureScan:'تصوير كشف',chooseScan:'اختيار صورة',call:'اتصال',scanProgress:'جارٍ قراءة الكشف على الجهاز...',scanTitle:'مراجعة بيانات الكشف',scanHint:'هذه بيانات مقترحة من الصورة. راجع الاسم ورقم الجوال والمبالغ وصححها قبل الإضافة.',scanOriginalLine:'النص المقروء',scanAdd:'إضافة السجلات المحددة',scanCancel:'إلغاء',scanConfidence:'مؤشر القراءة',scanNoText:'لم يتم التعرّف على جدول الكشف وعناوين أعمدته. صوّر الصفحة كاملة بشكل مستقيم وبإضاءة جيدة.',scanError:'تعذّرت قراءة الصورة. تأكد من وضوحها ثم أعد المحاولة.',csvPrivacyHint:'ملف CSV غير مشفّر؛ احفظه في مكان آمن لأنه يحتوي بيانات المشتركين.',confirmDisconnect:'تأكيد تسجيل حالة المشترك كمفصول؟',confirmActivate:'تأكيد تسجيل حالة المشترك كفعال؟',deleteNotebookAsk:'سيتم حذف الدفتر وجميع صفحاته. هل تريد المتابعة؟',menu:'القائمة',home:'الرئيسية',workspace:'مساحة العمل',organize:'إدارة المحتوى',close:'إغلاق'},
en:{app:'Note',subtitle:'A calm space for your thoughts and journals',all:'All',pinned:'Pinned',notes:'Notes',journal:'Journal',tasks:'Tasks',fav:'Favorites',archive:'Archive',trash:'Trash',new:'New note',search:'Search titles, content and tags',settings:'Settings',empty:'Nothing here yet',start:'Create a note to get started',back:'Back',title:'Title',body:'Write your thoughts here...',type:'Type',tag:'Category or folder',pin:'Pin',unpin:'Unpin',favorite:'Add to favorites',unfavorite:'Remove favorite',del:'Delete',restore:'Restore',erase:'Delete permanently',confirm:'Continue?',share:'Share',dark:'Dark mode',language:'Language',addTask:'Add task',task:'Write a task',saved:'Saved',saving:'Saving...',move:'Archive',unarchive:'Unarchive',backup:'Export backup',exportAll:'Export all notes',exportTasksCsv:'Export tasks as CSV',printAll:'Print all notes as PDF',import:'Import backup',importWarn:'Replace current data? Continue?',invalid:'Invalid backup file',untitled:'Untitled',priority:'Priority',normal:'Normal',high:'High',low:'Low',cancel:'Cancel',sort:'Sort',newest:'Newest first',oldest:'Oldest first',az:'Title A–Z',reminder:'Reminder',setReminder:'Save reminder',noReminder:'No reminder set',past:'Choose a future time',attachments:'Attachments',addPhoto:'Add photo',record:'Record audio',stop:'Stop recording',repeat:'Repeat',noRepeat:'Never',daily:'Daily',weekly:'Weekly',monthly:'Monthly',audioReady:'Recording saved',pdf:'Export PDF / Print',duplicate:'Duplicate note',color:'Note color',security:'Privacy & security',storageTitle:'Local storage could not be opened',storageProblem:'Could not encrypt or save your data. Retry or restore a backup.',storageLimit:'The notebook reached its safe storage limit. Remove some attachments or export a backup.',attachmentsLimit:'This note has reached its attachment limit.',storageHelp:'The local database could not be decrypted. Your stored data has not been overwritten. Restore a JSON backup to continue.',sharedNote:'Shared note',sharedImages:'Shared images',backupPassTitle:'Encrypt backup',backupPassTitleImport:'Enter backup password',backupPassLabel:'Backup password',backupPassConfirm:'Confirm password',backupPassMin:'Use a password with at least 10 characters.',backupPassMismatch:'The passwords do not match.',backupWrongPassword:'The password is incorrect or the file is damaged.',cryptoUnavailable:'Encryption is not supported on this device.',restoreBackup:'Restore backup',storageFileBad:'The backup file is not valid.',pinCode:'App lock PIN',lockNote:'Lock this note',unlockNote:'Unlock note',lockedPreview:'Locked note — enter your PIN to view content',notePinTitle:'This note is locked',currentPin:'Current PIN',confirmPin:'Confirm new PIN',pinSet:'Set or change PIN',pinRemove:'Remove PIN lock',pinHint:'Choose a 4–12 digit PIN. It will be required when opening the app.',pinEnter:'Enter your PIN',forgotPin:'Forgot PIN? Restore a backup',forgotPinWarn:'Current notes will be replaced by an encrypted backup, and the app PIN will be removed after a successful restore. An encrypted backup file and its password are required. Continue?',pinRecoveryFailed:'The backup was imported, but the app PIN could not be removed. Use biometrics if enabled or retry.',biometric:'Use fingerprint or device unlock',biometricUnavailable:'Biometric or device unlock is unavailable',accentLabel:'App accent color',pinWrong:'Incorrect PIN',pinOk:'App lock enabled',pinOff:'App lock removed',searchResults:'Search results',calendar:'Calendar',monthNotes:'Notes this month',weekdays:'Weekdays',today:'Today',notesOnDate:'Notes for this day',stats:'Your notes overview',total:'Total',completed:'Completed tasks',active:'Active',today:'Today',created:'Created',updated:'Last edited',due:'Reminder time',remove:'Remove',format:'Format',bold:'Bold',list:'List',quote:'Quote',dictate:'Voice typing',draw:'Draw with touch',clearDrawing:'Clear drawing',saveDrawing:'Save drawing',fontSize:'Font size',exportText:'Export text',noTasks:'No tasks yet',reminderSaved:'Reminder scheduled on this device',reminderOff:'Reminder cancelled',notification:'Allow notifications to receive reminders',permissionDenied:'Notifications are disabled. Enable them in system settings to receive reminders.',recording:'Recording...',addAudio:'Add recording',clearTrash:'Empty trash',trashAsk:'Permanently delete all items?',lockNow:'Lock app now',chooseColor:'Choose color',noCategory:'Uncategorized',tasksProgress:'Task progress',imagePreview:'Image preview',error:'The action could not be completed',notesCount:'notes',taskCount:'tasks',templates:'Start with a template',reminders:'Upcoming reminders',blankTemplate:'Blank note',dailyTemplate:'Daily journal',meetingTemplate:'Meeting notes',studyTemplate:'Study notes',ideasTemplate:'Idea notebook',tasksTemplate:'Task list',biometricUnavailable:'Biometric or device unlock is unavailable',accentLabel:'App accent color',notebookName:'Notebook name',notebooks:'Notebooks',notebook:'Notebook',createNotebook:'New notebook',notebookHint:'Create multiple notebooks and write in each one using ordered pages, like a paper notebook.',noNotebooks:'No notebooks yet.',pages:'Pages',newPage:'New page',pageTitle:'Page title',deletePage:'Delete page',deleteNotebook:'Delete notebook',exportNotebook:'Export notebook',printNotebook:'Print notebook PDF',pagePlaceholder:'Start writing on this page...',subscriberTitle:'Subscriber register',subscribers:'Subscribers',subscriberHint:'View each subscriber, status and balances in a clear mobile-friendly card.',addSubscriber:'Add subscriber',fullName:'Full name',address:'Address',phone:'Mobile number',amount:'Amount',accumulated:'Accumulated',status:'Status',powerStatus:'Electricity status',activeStatus:'Active',disconnected:'Disconnected',disconnectAction:'Disconnect',activateAction:'Activate',allStatuses:'All',searchSubscribers:'Search by name, address or mobile number',noSubscribers:'No subscribers in the register yet.',edit:'Edit',save:'Save',totalSubscribers:'Subscribers',totalAccumulated:'Total accumulated',exportSubscribers:'Export subscriber register CSV',requiredName:'Please enter the subscriber name.',invalidAmount:'Enter a valid non-negative amount.',deleteSubscriberAsk:'Delete this subscriber record?',createdBook:'New notebook',newPageName:'New page',lastPageClear:'This is the last page. Its contents will be cleared instead of deleting it. Continue?',noCurrency:'Amounts are shown without a currency label.',requiredItems:'Required items',requiredItemsHint:'List supplies or work required for this subscriber...',subscriberNotes:'Notes',subscriberNotesHint:'Add details or private notes about this subscriber...',captureScan:'Take photo of register',chooseScan:'Choose image',call:'Call',scanProgress:'Reading the register on this device...',scanTitle:'Review scanned records',scanHint:'These are suggestions from the image. Check and correct every name, phone number and amount before adding.',scanOriginalLine:'Recognized line',scanAdd:'Add selected records',scanCancel:'Cancel',scanConfidence:'Recognition confidence',scanNoText:'The ledger table headings were not recognized. Photograph the full page straight-on in good lighting.',scanError:'The image could not be read. Check the image and try again.',csvPrivacyHint:'CSV files are not encrypted. Store them safely because they contain subscriber information.',confirmDisconnect:'Mark this subscriber as disconnected?',confirmActivate:'Mark this subscriber as active?',deleteNotebookAsk:'This will delete the notebook and all its pages. Continue?',menu:'Menu',home:'Home',workspace:'Workspace',organize:'Organize',close:'Close'}};
const t=k=>words[data.lang][k]||k;
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const colors=['',' #f5dfbd','#d7e9f5','#dcebd9','#f2dce6','#e6def6','#f5e8a9'];
function persist(){
 try{
  const plain=JSON.stringify(data);
  if(plain.length>32*1024*1024){alert(t('storageLimit'));return false}
  let stored=data;
  if(window.NoteDevice&&NoteDevice.encryptData){
   const encrypted=NoteDevice.encryptData(plain);
   if(!encrypted)throw new Error('Local encryption failed');
   stored={sealed:true,version:1,payload:encrypted};
  }
  if(storageDb){
   const tx=storageDb.transaction('state','readwrite');
   tx.objectStore('state').put(stored,'app');
   tx.onerror=()=>alert(t('storageProblem'));
   return true;
  }
  localStorage.setItem('note.v1',JSON.stringify(stored));
  return true;
 }catch(e){alert(t('storageProblem'));return false}
}
async function persistDurably(){
 try{
  const plain=JSON.stringify(data);
  if(plain.length>32*1024*1024){alert(t('storageLimit'));return false}
  let stored=data;
  if(window.NoteDevice&&NoteDevice.encryptData){
   const encrypted=NoteDevice.encryptData(plain);
   if(!encrypted)throw new Error('Local encryption failed');
   stored={sealed:true,version:1,payload:encrypted};
  }
  if(storageDb){
   return await new Promise(resolve=>{
    let settled=false;
    const finish=value=>{if(!settled){settled=true;resolve(value)}};
    try{
     const tx=storageDb.transaction('state','readwrite');
     tx.objectStore('state').put(stored,'app');
     tx.oncomplete=()=>finish(true);
     tx.onerror=()=>finish(false);
     tx.onabort=()=>finish(false);
    }catch(e){finish(false)}
   });
  }
  localStorage.setItem('note.v1',JSON.stringify(stored));
  return true;
 }catch(e){alert(t('storageProblem'));return false}
}
function initStore(){
 if(!('indexedDB' in window)){storageReady=true;render();tryOpenPendingReminder();return}
 let req;
 try{req=indexedDB.open('NoteLocalStore',1)}catch(e){storageFailure=true;storageReady=true;render();return}
 req.onupgradeneeded=()=>{if(!req.result.objectStoreNames.contains('state'))req.result.createObjectStore('state')};
 req.onerror=()=>{storageFailure=true;storageReady=true;render()};
 req.onsuccess=()=>{
  storageDb=req.result;
  let finished=false;
  const fail=()=>{
   if(finished)return;
   finished=true;storageFailure=true;storageReady=true;render()
  };
  try{
   const readTx=storageDb.transaction('state','readonly');
   const get=readTx.objectStore('state').get('app');
   get.onsuccess=()=>{
    try{
     const stored=get.result;
     if(stored&&stored.sealed===true){
      const plain=window.NoteDevice&&NoteDevice.decryptData?NoteDevice.decryptData(stored.payload):null;
      if(!plain)throw new Error('Unable to decrypt local notes');
      data=normalizeData(JSON.parse(plain));
     }else if(stored&&Array.isArray(stored.notes)){
      data=normalizeData(stored);
     }else if(!stored&&storageFailure){
      throw new Error('Cached local data could not be decrypted');
     }
     const write=storageDb.transaction('state','readwrite');
     const encrypted=window.NoteDevice&&NoteDevice.encryptData?NoteDevice.encryptData(JSON.stringify(data)):null;
     if(window.NoteDevice&&NoteDevice.encryptData&&!encrypted)throw new Error('Unable to encrypt local notes');
     write.objectStore('state').put(encrypted?{sealed:true,version:1,payload:encrypted}:data,'app');
     write.oncomplete=()=>{
      if(finished)return;
      finished=true;
      storageFailure=false;
      try{localStorage.removeItem('note.v1')}catch(e){}
      storageReady=true;render();tryOpenPendingReminder()
     };
     write.onerror=fail;
     write.onabort=fail;
    }catch(e){fail()}
   };
   get.onerror=fail;
   readTx.onabort=fail;
  }catch(e){fail()}
 }
}
function syncNativeReminders(){
 if(!window.NoteDevice||!NoteDevice.getReminderTime)return false;
 let changed=false,now=Date.now();
 data.notes.forEach(n=>{
  let next=Number(NoteDevice.getReminderTime(n.id)||0);
  if(next>now&&next!==n.reminder){n.reminder=next;changed=true}
  else if(n.reminder>now&&next<=0&&NoteDevice.notificationsEnabled&&NoteDevice.notificationsEnabled()&&NoteDevice.scheduleReminder){
   let message=(n.body||(n.tasks||[]).map(x=>x.text).join(', ')).slice(0,120);
   if(NoteDevice.scheduleReminder(n.id,n.title||t('untitled'),message,n.reminder,n.repeat||'none')){
    let scheduled=Number(NoteDevice.getReminderTime(n.id)||0);
    if(scheduled>0&&scheduled!==n.reminder){n.reminder=scheduled;changed=true}
   }
  }else if(n.reminder>0&&n.reminder<=now&&next<=0){n.reminder=0;changed=true}
 });
 if(changed)persist();
 return changed;
}
window.refreshReminders=function(){let changed=syncNativeReminders();if(changed&&(view==='home'||view==='calendar'))render()};
let appliedStyleKey=null,appliedBarDark=null;
function style(){
 const key=JSON.stringify([data.lang,!!data.dark,data.accent||'#147762',data.fontSize||16]);
 if(key!==appliedStyleKey){
  document.title=t('app');document.documentElement.lang=data.lang;document.documentElement.dir=data.lang==='ar'?'rtl':'ltr';
  document.body.className=data.dark?'dark':'';
  document.documentElement.style.setProperty('--accent',data.accent||'#147762');
  document.documentElement.style.fontSize=(data.fontSize||16)+'px';appliedStyleKey=key;
 }
 if(appliedBarDark!==!!data.dark&&window.NoteDevice&&NoteDevice.setSystemBarTheme){NoteDevice.setSystemBarTheme(!!data.dark);appliedBarDark=!!data.dark}
}
function btn(label,action,cls=''){return '<button class="'+cls+'" onclick="'+action+'">'+esc(t(label))+'</button>'}
function menuButton(){
 return '<button class="menu-button" type="button" aria-label="'+esc(t('menu'))+'" title="'+esc(t('menu'))+'" onclick="openDrawer()"><span></span><span></span><span></span></button>'
}
function backBtn(action){
 return '<div class="header-actions">'+menuButton()+btn('back',action)+'</div>'
}
function closeDrawer(){
 const layer=document.getElementById('navLayer');if(layer)layer.remove()
}
function navigate(target,selectedFilter='all'){
 closeDrawer();
 view=target;
 if(target==='home')filter=selectedFilter||'all';
 if(target==='calendar')calCursor=new Date();
 render()
}
function openDrawer(){
 closeDrawer();
 const sections=[
  {title:'workspace',items:[['home','⌂','home','all'],['notebooks','▤','notebooks','all'],['subscribers','▥','subscribers','all'],['calendar','▦','calendar','all']]},
  {title:'organize',items:[['all','◫','home','all'],['notes','▤','home','notes'],['journal','▧','home','journal'],['tasks','☑','home','tasks'],['pinned','⌖','home','pinned'],['fav','☆','home','fav'],['archive','▱','home','archive'],['trash','⌫','home','trash']]},
  {title:'settings',items:[['settings','⚙','settings','all']]}
 ];
 let body=sections.map(section=>'<section class="drawer-group"><div class="drawer-group-title">'+t(section.title)+'</div>'+section.items.map(item=>{
  const active=view===item[2]&&(item[2]!=='home'||filter===item[3]);
  return '<button class="drawer-item '+(active?'active':'')+'" data-view="'+item[2]+'" data-filter="'+item[3]+'" onclick="navigate(this.dataset.view,this.dataset.filter)"><span class="drawer-icon">'+item[1]+'</span><span class="drawer-item-label">'+t(item[0])+'</span></button>'
 }).join('')+'</section>').join('');
 document.body.insertAdjacentHTML('beforeend','<div id="navLayer"><button class="drawer-scrim" aria-label="'+t('close')+'" onclick="closeDrawer()"></button><aside class="side-drawer" role="dialog" aria-label="'+t('menu')+'"><div class="drawer-top"><div class="drawer-brand"><span class="drawer-brand-mark">ن</span><div><b>'+t('app')+'</b><small>'+t('subtitle')+'</small></div></div><button class="drawer-close" onclick="closeDrawer()" aria-label="'+t('close')+'">×</button></div>'+body+'<div class="drawer-footer"><b>'+t('app')+'</b>'+t('subtitle')+'</div></aside></div>');
}
function render(){
 style();
 if(!unlocked){closeDrawer();return lockScreen()}
 if(storageFailure){closeDrawer();return storageRecoveryScreen()}
 syncNativeReminders();
 if(view==='edit')return editor();
 if(view==='settings')return settings();
 if(view==='calendar')return calendar();
 if(view==='notebooks')return notebooks();
 if(view==='notebookEditor')return notebookEditor();
 if(view==='subscribers')return subscribers();
 if(view==='subscriberEditor')return subscriberEditor();
 home()
}
function storageRecoveryScreen(){
 app.innerHTML='<section class="lock"><div class="lock-mark">🔒</div><h1>'+t('storageTitle')+'</h1><p>'+t('storageHelp')+'</p><label class="field">'+t('restoreBackup')+'</label><input id="recoveryFile" type="file" accept=".json,application/json"><p class="hint">'+t('storageFileBad')+'</p></section>';
 const input=document.getElementById('recoveryFile');
 input.onchange=async e=>{
  const file=e.target.files&&e.target.files[0];if(!file)return;
  try{await restoreBackupFromFile(file,true)}finally{input.value=''}
 };
}
function lockScreen(){let bio=window.NoteDevice&&NoteDevice.hasPin&&NoteDevice.hasPin();app.innerHTML='<section class="lock"><div class="lock-mark">✦</div><h1>'+t('app')+'</h1><p>'+t('pinEnter')+'</p><input id="unlockPin" type="password" inputmode="numeric" maxlength="12" autocomplete="off"><p id="lockError" class="danger"></p><button class="primary" onclick="unlockApp()">'+(data.lang==='ar'?'فتح التطبيق':'Unlock')+'</button>'+(bio?'<p><button onclick="startBiometric()">'+t('biometric')+'</button></p>':'')+'<p><button onclick="forgotPinRestore()">'+t('forgotPin')+'</button></p><input id="forgotPinFile" type="file" accept=".json,application/json" hidden></section>';document.getElementById('unlockPin').focus();document.getElementById('unlockPin').onkeydown=e=>{if(e.key==='Enter')unlockApp()};document.getElementById('forgotPinFile').onchange=async e=>{let file=e.target.files&&e.target.files[0];if(!file)return;try{await restoreBackupFromFile(file,false,true)}finally{e.target.value=''}}}
function forgotPinRestore(){if(!confirm(t('forgotPinWarn')))return;document.getElementById('forgotPinFile').click()}
function unlockApp(){let p=document.getElementById('unlockPin').value;if(window.NoteDevice&&NoteDevice.verifyPin&&NoteDevice.verifyPin(p)){unlocked=true;if(NoteDevice.setSecureScreen)NoteDevice.setSecureScreen(false);tryOpenPendingReminder();if(!window.pendingReminderNoteId&&!window.pendingSharedText&&!window.pendingSharedImages?.length&&!window.pendingNewNote)render()}else document.getElementById('lockError').textContent=t('pinWrong')}
function startBiometric(){if(window.NoteDevice&&NoteDevice.biometricUnlock)NoteDevice.biometricUnlock()}
window.onBiometricResult=function(ok){if(ok){unlocked=true;if(window.NoteDevice&&NoteDevice.setSecureScreen)NoteDevice.setSecureScreen(false);tryOpenPendingReminder();if(!window.pendingReminderNoteId&&!window.pendingSharedText&&!window.pendingSharedImages?.length&&!window.pendingNewNote)render()}else{let e=document.getElementById('lockError');if(e)e.textContent=t('biometricUnavailable')}};
function dateKey(value){if(!value)return '';let d=new Date(value);return d.getFullYear()+'-'+String(d.getMonth()+1).padStart(2,'0')+'-'+String(d.getDate()).padStart(2,'0')}
function openCalendarDay(key){filter='day:'+key;view='home';render()}
function moveCalendarMonth(delta){calCursor=new Date(calCursor.getFullYear(),calCursor.getMonth()+delta,1);calendar()}
function calendar(){
 let y=calCursor.getFullYear(),m=calCursor.getMonth(),first=new Date(y,m,1),days=new Date(y,m+1,0).getDate(),offset=(first.getDay()+6)%7;
 let title=calCursor.toLocaleDateString(data.lang,{month:'long',year:'numeric'}),week=data.lang==='ar'?['الإثنين','الثلاثاء','الأربعاء','الخميس','الجمعة','السبت','الأحد']:['Mon','Tue','Wed','Thu','Fri','Sat','Sun'];
 let cells='';for(let i=0;i<offset;i++)cells+='<div class="calendar-blank"></div>';
 for(let day=1;day<=days;day++){let key=y+'-'+String(m+1).padStart(2,'0')+'-'+String(day).padStart(2,'0');let items=data.notes.filter(n=>!n.deleted&&!n.archived&&(dateKey(n.created||n.updated)===key||dateKey(n.reminder)===key));let reminders=items.filter(n=>dateKey(n.reminder)===key).length;let todayKey=dateKey(Date.now());cells+='<button class="calendar-day '+(key===todayKey?'calendar-today':'')+'" onclick="openCalendarDay(\''+key+'\')"><b>'+day+'</b>'+(items.length?'<span class="calendar-dot"></span>':'')+(reminders?'<small>◷ '+reminders+'</small>':'')+'</button>'}
 app.innerHTML='<header>'+backBtn("view='home';render()")+'<h2>'+t('calendar')+'</h2></header><section class="section"><div class="row"><button class="fit" onclick="moveCalendarMonth(-1)">‹</button><h3 style="text-align:center;flex:1">'+esc(title)+'</h3><button class="fit" onclick="moveCalendarMonth(1)">›</button><button class="fit" onclick="calCursor=new Date();calendar()">'+t('today')+'</button></div><div class="calendar-grid calendar-week">'+week.map(x=>'<small>'+x+'</small>').join('')+'</div><div class="calendar-grid">'+cells+'</div></section><p class="hint">'+t('notesOnDate')+'</p>'
}
function home(){
 let filters=['all','pinned','notes','journal','tasks','reminders','fav','archive','trash'];
 let tags=Array.from(new Set(data.notes.filter(n=>!n.deleted&&!n.archived&&n.tag).map(n=>n.tag))).sort();
 window.noteTagOptions=tags;
 let count=data.notes.filter(n=>!n.deleted&&!n.archived).length;
 let taskCount=data.notes.filter(n=>!n.deleted&&n.type==='tasks').reduce((a,n)=>a+(n.tasks||[]).length,0);
 let done=data.notes.filter(n=>!n.deleted&&n.type==='tasks').reduce((a,n)=>a+(n.tasks||[]).filter(x=>x.done).length,0);
 let today=new Date().toLocaleDateString(data.lang,{weekday:'short',day:'numeric',month:'short'});
 app.innerHTML='<header class="home-header"><div class="brand-line">'+menuButton()+'<span class="brand-mark">ن</span><div class="brand-copy"><h1>'+t('app')+'</h1><small>'+t('subtitle')+'</small></div></div><span class="home-date">'+esc(today)+'</span></header>'+
 '<section class="welcome-card"><div class="welcome-copy"><span class="welcome-kicker">'+t('home')+'</span><h2>'+t('start')+'</h2><p>'+t('subtitle')+'</p></div><div class="welcome-symbol" aria-hidden="true">✎</div></section>'+
 '<div class="stats"><div class="stat"><span class="stat-mark">▤</span><b>'+count+'</b><small>'+t('total')+'</small></div><div class="stat"><span class="stat-mark">✓</span><b>'+done+'/'+taskCount+'</b><small>'+t('completed')+'</small></div><div class="stat"><span class="stat-mark">☆</span><b>'+data.notes.filter(n=>!n.deleted&&n.fav).length+'</b><small>'+t('fav')+'</small></div></div>'+
 '<div class="search-panel"><span class="search-icon" aria-hidden="true">⌕</span><input id="search" aria-label="'+t('search')+'" placeholder="'+t('search')+'" value="'+esc(search)+'"></div>'+
 '<div class="section-heading"><div><small>'+t('home')+'</small><h2>'+t('notes')+'</h2></div><small>'+count+' '+t('notesCount')+'</small></div>'+
 '<div class="chips">'+filters.map(f=>'<button class="'+(filter===f?'active':'')+'" onclick="filter=\''+f+'\';render()">'+t(f)+'</button>').join('')+tags.map((tag,i)=>'<button class="'+(filter==='tag:'+tag?'active':'')+'" onclick="filterTag('+i+')">'+esc(tag)+'</button>').join('')+(filter.startsWith('day:')?'<button class="active" onclick="filter=\'all\';render()">'+filter.slice(4)+' ×</button>':'')+'</div>'+
 '<div class="sort-row"><small>'+t('sort')+'</small><select id="sort"><option value="new">'+t('newest')+'</option><option value="old">'+t('oldest')+'</option><option value="az">'+t('az')+'</option></select></div><div id="results"></div>'+
 '<button class="primary fab" onclick="newNote()">＋ '+t('new')+'</button>';
 let homeSearchTimer=null;
 document.getElementById('search').oninput=e=>{
  search=e.target.value;clearTimeout(homeSearchTimer);
  homeSearchTimer=setTimeout(()=>{if(view==='home'&&document.getElementById('results'))results()},120);
 };
 let sort=document.getElementById('sort');sort.value=data.sort;sort.onchange=e=>{data.sort=e.target.value;persist();results()};
 results()
}
function filterTag(i){filter='tag:'+((window.noteTagOptions||[])[i]||'');render()}
function makeId(){return Date.now().toString(36)+Math.random().toString(36).slice(2,9)}
function formatMoney(value){return Number(value||0).toLocaleString(data.lang,{maximumFractionDigits:2})}
function currentNotebook(){return data.notebooks.find(b=>b.id===activeNotebookId)||null}
function currentNotebookPage(){let b=currentNotebook();return b&&b.pages.find(p=>p.id===activeNotebookPageId)||null}
function newNotebook(){
 let now=Date.now(),page={id:makeId(),title:'',body:'',created:now,updated:now};
 let book={id:makeId(),title:t('createdBook'),created:now,updated:now,pages:[page]};
 data.notebooks.unshift(book);activeNotebookId=book.id;activeNotebookPageId=page.id;persist();view='notebookEditor';render()
}
function openNotebook(id){let b=data.notebooks.find(x=>x.id===id);if(!b)return;activeNotebookId=id;activeNotebookPageId=b.pages[0]?.id||null;view='notebookEditor';render()}
function notebooks(){
 app.innerHTML='<header>'+backBtn("view='home';render()")+'<h2>'+t('notebooks')+'</h2></header><p class="muted">'+t('notebookHint')+'</p><div class="cards">'+data.notebooks.slice().sort((a,b)=>b.updated-a.updated).map(b=>'<button class="notebook-card" onclick="openNotebook(\''+b.id+'\')"><small>'+b.pages.length+' '+t('pages')+'</small><h3>'+esc(b.title||t('notebook'))+'</h3><span class="muted">'+new Date(b.updated).toLocaleDateString(data.lang)+'</span></button>').join('')+'</div>'+(data.notebooks.length?'':'<div class="empty">'+t('noNotebooks')+'</div>')+'<button class="primary fab" onclick="newNotebook()">＋ '+t('createNotebook')+'</button>'
}
function saveNotebookChanges(){
 let b=currentNotebook(),p=currentNotebookPage();if(!b||!p)return;
 const title=document.getElementById('bookTitle'),pageTitle=document.getElementById('bookPageTitle'),body=document.getElementById('bookPageBody');
 if(title)b.title=title.value.slice(0,160);if(pageTitle)p.title=pageTitle.value.slice(0,160);if(body)p.body=body.value.slice(0,250000);
 b.updated=Date.now();p.updated=Date.now();
 if(bookSaveTimer)clearTimeout(bookSaveTimer);
 let status=document.getElementById('bookSaveStatus');if(status)status.textContent=t('saving');
 bookSaveTimer=setTimeout(()=>{bookSaveTimer=null;persist();let el=document.getElementById('bookSaveStatus');if(el)el.textContent=t('saved')},280)
}
function flushNotebookChanges(){
 if(bookSaveTimer){clearTimeout(bookSaveTimer);bookSaveTimer=null}
 let b=currentNotebook(),p=currentNotebookPage();
 if(b&&p){let title=document.getElementById('bookTitle'),pt=document.getElementById('bookPageTitle'),body=document.getElementById('bookPageBody');if(title)b.title=title.value.slice(0,160);if(pt)p.title=pt.value.slice(0,160);if(body)p.body=body.value.slice(0,250000);b.updated=Date.now();p.updated=Date.now()}
 persist()
}
function notebookEditor(){
 let b=currentNotebook();if(!b){view='notebooks';return notebooks()}
 if(!b.pages.length){let now=Date.now();b.pages.push({id:makeId(),title:'',body:'',created:now,updated:now})}
 if(!b.pages.some(p=>p.id===activeNotebookPageId))activeNotebookPageId=b.pages[0].id;
 let p=currentNotebookPage();
 app.innerHTML='<header>'+backBtn('closeNotebookEditor()')+'<small id="bookSaveStatus">'+t('saved')+'</small></header><label class="field">'+t('notebookName')+'</label><input id="bookTitle" maxlength="160" value="'+esc(b.title)+'"><div class="toolbar">'+btn('newPage','newNotebookPage()','primary')+btn('exportNotebook','exportNotebook()')+btn('printNotebook','printNotebook()')+btn('deleteNotebook','deleteNotebook()','danger')+'</div><label class="field">'+t('pages')+'</label><div class="page-tabs">'+b.pages.map((page,i)=>'<button class="'+(page.id===p.id?'active':'')+'" onclick="openNotebookPage(\''+page.id+'\')">'+(i+1)+'. '+esc(page.title||t('newPageName'))+'</button>').join('')+'</div><label class="field">'+t('pageTitle')+'</label><input id="bookPageTitle" maxlength="160" value="'+esc(p.title)+'" placeholder="'+t('pageTitle')+'"><textarea class="notebook-writing" id="bookPageBody" maxlength="250000" placeholder="'+t('pagePlaceholder')+'">'+esc(p.body)+'</textarea><div class="toolbar">'+btn('deletePage','deleteNotebookPage()','danger')+'</div>';
 ['bookTitle','bookPageTitle','bookPageBody'].forEach(id=>document.getElementById(id).oninput=saveNotebookChanges)
}
function closeNotebookEditor(){flushNotebookChanges();view='notebooks';render()}
function openNotebookPage(id){flushNotebookChanges();let b=currentNotebook();if(!b||!b.pages.some(p=>p.id===id))return;activeNotebookPageId=id;render()}
function newNotebookPage(){flushNotebookChanges();let b=currentNotebook();if(!b)return;let now=Date.now(),p={id:makeId(),title:'',body:'',created:now,updated:now};b.pages.push(p);activeNotebookPageId=p.id;b.updated=now;persist();render()}
function deleteNotebookPage(){let b=currentNotebook(),p=currentNotebookPage();if(!b||!p)return;if(b.pages.length===1){if(!confirm(t('lastPageClear')))return;p.title='';p.body='';p.updated=Date.now()}else{if(!confirm(t('confirm')))return;let i=b.pages.findIndex(x=>x.id===p.id);b.pages.splice(i,1);activeNotebookPageId=b.pages[Math.max(0,i-1)].id}b.updated=Date.now();persist();render()}
function deleteNotebook(){let b=currentNotebook();if(!b||!confirm(t('deleteNotebookAsk')))return;data.notebooks=data.notebooks.filter(x=>x.id!==b.id);activeNotebookId=null;activeNotebookPageId=null;persist();view='notebooks';render()}
function notebookPlain(b){return '# '+(b.title||t('notebook'))+'\n\n'+b.pages.map((p,i)=>'## '+(i+1)+'. '+(p.title||t('newPageName'))+'\n\n'+p.body).join('\n\n--------------------\n\n')}
function exportNotebook(){let b=currentNotebook();if(!b)return;let plain=notebookPlain(b);if(window.NoteDevice&&NoteDevice.saveTextFile)NoteDevice.saveTextFile((b.title||'Notebook')+'.txt','text/plain',plain);else if(window.NoteDevice&&NoteDevice.share)NoteDevice.share(plain)}
function printNotebook(){let b=currentNotebook();if(!b)return;let sections=b.pages.map((p,i)=>'<section style="page-break-inside:avoid;margin-bottom:30px"><h2>'+(i+1)+'. '+esc(p.title||t('newPageName'))+'</h2><hr>'+esc(p.body).replace(/\n/g,'<br>')+'</section>').join('<hr style="margin:28px 0">');let html='<html><meta charset="utf-8"><body style="font:16px sans-serif;padding:28px;line-height:1.8"><h1>'+esc(b.title||t('notebook'))+'</h1>'+sections+'</body></html>';if(window.NoteDevice&&NoteDevice.printNote)NoteDevice.printNote(b.title||'Notebook',html)}
function newSubscriber(){subscriberDraft={id:makeId(),fullName:'',address:'',phone:'',amount:0,accumulated:0,status:'active',required:'',notes:'',created:Date.now(),updated:Date.now()};view='subscriberEditor';render()}
function editSubscriber(id){let c=data.subscribers.find(x=>x.id===id);if(!c)return;subscriberDraft=JSON.parse(JSON.stringify(c));view='subscriberEditor';render()}
function subscriberEditor(){
 let c=subscriberDraft;if(!c){view='subscribers';return subscribers()}
 app.innerHTML='<header>'+backBtn("subscriberDraft=null;view='subscribers';render()")+'<h2>'+t('subscriberTitle')+'</h2></header><section class="section"><div class="form-grid"><div><label class="field">'+t('fullName')+'</label><input id="subscriberName" maxlength="160" value="'+esc(c.fullName)+'" autocomplete="name"></div><div><label class="field">'+t('phone')+'</label><input id="subscriberPhone" type="tel" maxlength="60" value="'+esc(c.phone)+'" autocomplete="tel"></div><div><label class="field">'+t('address')+'</label><input id="subscriberAddress" maxlength="500" value="'+esc(c.address)+'"></div><div><label class="field">'+t('powerStatus')+'</label><select id="subscriberStatus"><option value="active" '+(c.status==='active'?'selected':'')+'>'+t('activeStatus')+'</option><option value="disconnected" '+(c.status==='disconnected'?'selected':'')+'>'+t('disconnected')+'</option></select></div><div><label class="field">'+t('amount')+'</label><input id="subscriberAmount" type="number" min="0" max="1000000000000" step="0.01" value="'+Number(c.amount||0)+'" inputmode="decimal"></div><div><label class="field">'+t('accumulated')+'</label><input id="subscriberAccumulated" type="number" min="-1000000000000" max="1000000000000" step="0.01" value="'+Number(c.accumulated||0)+'" inputmode="decimal"></div><div class="subscriber-field-wide"><label class="field">'+t('requiredItems')+'</label><textarea class="subscriber-mini-textarea" id="subscriberRequired" rows="3" maxlength="1200" placeholder="'+t('requiredItemsHint')+'">'+esc(c.required||'')+'</textarea></div><div class="subscriber-field-wide"><label class="field">'+t('subscriberNotes')+'</label><textarea class="subscriber-mini-textarea" id="subscriberNotes" rows="4" maxlength="4000" placeholder="'+t('subscriberNotesHint')+'">'+esc(c.notes||'')+'</textarea></div></div><p class="hint">'+t('noCurrency')+'</p><div class="toolbar"><button class="primary" onclick="saveSubscriber()">'+t('save')+'</button>'+btn('cancel',"subscriberDraft=null;view='subscribers';render()")+'</div></section>'
}
function saveSubscriber(){
 if(!subscriberDraft)return;
 let name=document.getElementById('subscriberName').value.trim(),address=document.getElementById('subscriberAddress').value.trim(),phone=document.getElementById('subscriberPhone').value.trim();
 let amountText=document.getElementById('subscriberAmount').value,accText=document.getElementById('subscriberAccumulated').value;
 let amount=amountText===''?0:Number(amountText),accumulated=accText===''?0:Number(accText);
 if(!name){alert(t('requiredName'));return}
 if(!Number.isFinite(amount)||amount<0||amount>1e12||!Number.isFinite(accumulated)||Math.abs(accumulated)>1e12){alert(t('invalidAmount'));return}
 subscriberDraft.fullName=name;subscriberDraft.address=address;subscriberDraft.phone=phone;
 subscriberDraft.amount=Math.round(amount*100)/100;subscriberDraft.accumulated=Math.round(accumulated*100)/100;
 subscriberDraft.required=document.getElementById('subscriberRequired').value.trim().slice(0,1200);
 subscriberDraft.notes=document.getElementById('subscriberNotes').value.trim().slice(0,4000);
 subscriberDraft.status=document.getElementById('subscriberStatus').value==='disconnected'?'disconnected':'active';subscriberDraft.updated=Date.now();
 let i=data.subscribers.findIndex(x=>x.id===subscriberDraft.id);if(i>=0)data.subscribers[i]=subscriberDraft;else data.subscribers.unshift(subscriberDraft);
 subscriberDraft=null;persist();view='subscribers';render()
}
function toggleSubscriberStatus(id){let c=data.subscribers.find(x=>x.id===id);if(!c)return;if(!confirm(t(c.status==='active'?'confirmDisconnect':'confirmActivate')))return;c.status=c.status==='active'?'disconnected':'active';c.updated=Date.now();persist();subscribers()}
function deleteSubscriber(id){if(!confirm(t('deleteSubscriberAsk')))return;data.subscribers=data.subscribers.filter(x=>x.id!==id);persist();subscribers()}
function setSubscriberFilter(value){subscriberFilter=value;subscribers()}
function dialSubscriber(id){
 const record=data.subscribers.find(x=>x.id===id);if(!record||!record.phone)return;
 if(window.NoteDevice&&NoteDevice.dialNumber)NoteDevice.dialNumber(normalizeSubscriberPhone(record.phone).replace(/[^0-9+*#]/g,''));
}
function captureSubscriberScan(){
 if(window.NoteDevice&&NoteDevice.captureSubscriberScan)NoteDevice.captureSubscriberScan();
 else alert(t('scanError'))
}
function pickSubscriberScan(){
 if(window.NoteDevice&&NoteDevice.pickSubscriberScan)NoteDevice.pickSubscriberScan();
 else alert(t('scanError'))
}
function westernDigits(value){
 const arabic='٠١٢٣٤٥٦٧٨٩',persian='۰۱۲۳۴۵۶۷۸۹';
 return String(value||'').replace(/[٠-٩۰-۹]/g,ch=>{
  let i=arabic.indexOf(ch);return String(i>=0?i:persian.indexOf(ch))
 })
}
function normalizeSubscriberPhone(value){
 let digits=westernDigits(value).replace(/\D/g,'');
 if(digits.length===12&&digits.startsWith('970'))digits=digits.slice(3);
 if(digits.length===9&&/^5[69]\d{7}$/.test(digits))digits='0'+digits;
 return digits;
}
function parseSubscriberOcrText(raw){
 const source=String(raw||'');
 if(source.indexOf('ocrx_word')!==-1){
  const words=[],pattern=/<span\b(?=[^>]*class=['"][^'"]*\bocrx_word\b[^'"]*['"])[^>]*>([\s\S]*?)<\/span>/gi;
  let match;
  const decode=value=>String(value||'').replace(/<[^>]*>/g,' ').replace(/&#x([0-9a-f]+);/gi,(_,n)=>String.fromCharCode(parseInt(n,16))).replace(/&#(\d+);/g,(_,n)=>String.fromCharCode(Number(n))).replace(/&nbsp;/gi,' ').replace(/&amp;/gi,'&').replace(/&lt;/gi,'<').replace(/&gt;/gi,'>').replace(/\s+/g,' ').trim();
  while((match=pattern.exec(source))!==null){
   const attrs=match[0].slice(0,match[0].indexOf('>'));
   const title=(attrs.match(/\btitle=['"]([^'"]+)['"]/i)||[])[1]||'';
   const box=title.match(/bbox\s+(-?\d+)\s+(-?\d+)\s+(-?\d+)\s+(-?\d+)/i);
   const confidence=title.match(/x_wconf\s+(\d+)/i);
   const text=decode(match[1]);
   if(!box||!text)continue;
   const x1=Number(box[1]),y1=Number(box[2]),x2=Number(box[3]),y2=Number(box[4]);
   if(!(x2>x1&&y2>y1))continue;
   words.push({text,conf:confidence?Number(confidence[1]):0,x1,y1,x2,y2,cx:(x1+x2)/2,cy:(y1+y2)/2,h:y2-y1});
  }
  if(words.length>=12){
   const heights=words.map(w=>w.h).sort((a,b)=>a-b),medianHeight=heights[Math.floor(heights.length/2)]||14;
   const tolerance=Math.max(8,medianHeight*.82),rows=[];
   words.sort((a,b)=>a.cy-b.cy||b.cx-a.cx).forEach(w=>{
    let row=rows[rows.length-1];
    if(!row||Math.abs(row.cy-w.cy)>tolerance){row={cy:w.cy,words:[]};rows.push(row)}
    row.words.push(w);row.cy=row.words.reduce((sum,item)=>sum+item.cy,0)/row.words.length;
   });
   const norm=value=>String(value||'').toLowerCase().replace(/[\u064b-\u065f\u0670\u0640]/g,'').replace(/[^\u0600-\u06ffa-z0-9]/gi,'');
   const headerRules={fullName:/الاسم|اسم/,phone:/الجوال|الهاتف/,address:/المنطقة|منطقه/,accumulated:/المتأخرات|المتاخرات/,amount:/المبلغ/,required:/المطلوب/,notes:/ملاحظ/};
   const headerText=row=>norm(row.words.map(w=>w.text).join(' '));
   const headerScore=row=>Object.keys(headerRules).filter(key=>headerRules[key].test(headerText(row))).length;
   let header=null,bestScore=0;
   rows.slice(0,Math.min(rows.length,24)).forEach(row=>{const score=headerScore(row);if(score>bestScore){bestScore=score;header=row}});
   if(header&&bestScore>=3&&headerRules.fullName.test(headerText(header))&&headerRules.phone.test(headerText(header))){
    const centers={};
    Object.keys(headerRules).forEach(key=>{
     const found=header.words.filter(w=>headerRules[key].test(norm(w.text)));
     if(found.length)centers[key]=found.reduce((sum,w)=>sum+w.cx,0)/found.length;
    });
    const order=Object.keys(centers).sort((a,b)=>centers[a]-centers[b]);
    const pageBox=source.match(/bbox\s+0\s+0\s+(\d+)\s+(\d+)/i);
    const pageWidth=pageBox?Number(pageBox[1]):Math.max(...words.map(w=>w.x2))+medianHeight*3;
    const bounds={};
    // If the handwritten notes header itself is missed, infer the left edge
    // from the first two printed headers so pen notes in the blank first column
    // cannot leak into the required-value column.
    const inferredFirstLeft=order.length>1?Math.max(0,centers[order[0]]-(centers[order[1]]-centers[order[0]])/2):0;
    order.forEach((key,index)=>{
     const x=centers[key],prev=index?centers[order[index-1]]:null,next=index<order.length-1?centers[order[index+1]]:null;
     bounds[key]={left:prev===null?inferredFirstLeft:(prev+x)/2,right:next===null?pageWidth:(x+next)/2};
    });
    const getCell=(row,key)=>row.words.filter(w=>bounds[key]&&w.cx>=bounds[key].left&&w.cx<bounds[key].right);
    const textCell=(cell,minConfidence=60,rtl=false)=>cell.filter(w=>w.conf>=minConfidence).sort((a,b)=>rtl?b.cx-a.cx:a.cx-b.cx).map(w=>w.text).join(' ').trim();
    const numberCell=cell=>{
     const text=westernDigits(textCell(cell,48,false)).replace(/[٬،٫]/g,'.').replace(/,/g,'.').replace(/[^\d.-]/g,'');
     const found=text.match(/-?\d{1,10}(?:\.\d{1,2})?/);
     if(!found)return '';
     const n=Number(found[0]);return Number.isFinite(n)&&Math.abs(n)<=1e12?String(Math.round(n*100)/100):'';
    };
    const candidates=[];
    rows.filter(row=>row!==header&&row.cy>header.cy+medianHeight*1.25).forEach(row=>{
     const nameWords=getCell(row,'fullName').filter(w=>w.conf>=62&&/[\u0600-\u06ff]/.test(w.text)&&/[\u0600-\u06ffA-Za-z]/.test(w.text));
     const fullName=nameWords.sort((a,b)=>b.cx-a.cx).map(w=>w.text.replace(/[^\u0600-\u06ffA-Za-z'()-]/g,'')).filter(Boolean).join(' ').replace(/\s+/g,' ').trim();
     const phoneText=westernDigits(textCell(getCell(row,'phone'),48,false)),digits=phoneText.replace(/\D/g,'');
     const phoneMatch=digits.match(/(?:970)?0?5[69]\d{7}/);let phone=phoneMatch?normalizeSubscriberPhone(phoneMatch[0]):'';
     const addressWords=getCell(row,'address').filter(w=>w.conf>=58);
     let address=textCell(addressWords,58,true).replace(/[^\u0600-\u06ffa-z0-9\s.-]/gi,' ').replace(/\s+/g,' ').trim();
     if(address.length>80||/^[\d.,-]+$/.test(address))address='';
     const accumulated=numberCell(getCell(row,'accumulated')),amount=numberCell(getCell(row,'amount')),required=numberCell(getCell(row,'required'));
     const used=[...nameWords,...getCell(row,'phone').filter(w=>w.conf>=48),...addressWords,...getCell(row,'accumulated').filter(w=>w.conf>=48),...getCell(row,'amount').filter(w=>w.conf>=48),...getCell(row,'required').filter(w=>w.conf>=48)];
     const rowConfidence=used.length?Math.round(used.reduce((sum,w)=>sum+w.conf,0)/used.length):0;
     const hasSubscriberContent=fullName.length>=2||phone.length>=8||address.length>0||accumulated!==''||amount!==''||required!=='';
     if(hasSubscriberContent){
      candidates.push({raw:[fullName,phone,address,accumulated,amount,required].filter(Boolean).join(' | '),fullName:fullName.slice(0,160),phone,address:address.slice(0,500),amount:amount||'0',accumulated:accumulated||'0',required,status:'active',confidence:rowConfidence,include:fullName.length>=3&&phone.length>=9&&rowConfidence>=68});
     }
    });
    if(candidates.length)return candidates;
   }
  }
 }
 if(source.indexOf('ocrx_word')!==-1)return [];
 const lines=source.replace(/\r/g,'\n').split(/\n+/).map(x=>x.trim()).filter(x=>x.length>=2).slice(0,300);
 return lines.map(line=>{
  const normalized=westernDigits(line).replace(/[|¦]/g,' '),phonePattern=/(?:\+?970[\s-]?)?0?5[69][\s-]?\d{3}[\s-]?\d{4}/,phoneMatch=normalized.match(phonePattern);
  const phone=phoneMatch?normalizeSubscriberPhone(phoneMatch[0].replace(/[\s-]+/g,'')):'',status=/مفصول|فصل|مقطوع|disconnected/i.test(normalized)?'disconnected':'active';
  const columns=normalized.split(/\t+|\s{2,}/).map(x=>x.trim()).filter(Boolean),values=[];let fullName='',address='';
  if(columns.length>1){
   const textColumns=columns.filter(column=>{
    if(phonePattern.test(column)||/مفصول|فصل|مقطوع|disconnected/i.test(column))return false;
    if(/^-?\d+(?:[.,]\d{1,2})?$/.test(column)){values.push(column);return false}
    return /[^\d\s.,-]/.test(column)
   });
   fullName=(textColumns[0]||'').replace(/\s+/g,' ').trim();address=textColumns.slice(1).join(' ').slice(0,500);
  }else{
   let remaining=normalized;if(phoneMatch)remaining=remaining.replace(phoneMatch[0],' ');
   remaining=remaining.replace(/مفصول|فصل|مقطوع|disconnected/ig,' ');
   remaining=remaining.replace(/(^|[^\d])(-?\d{1,9}(?:[.,]\d{1,2})?)(?=$|[^\d])/g,(all,prefix,value)=>{values.push(value);return prefix+' '});
   fullName=remaining.replace(/[,:;،؛|]+/g,' ').replace(/\s+/g,' ').trim();
  }
  const money=value=>{let n=Number(String(value||'').replace(/,/g,'.'));return Number.isFinite(n)&&Math.abs(n)<=1e12?String(Math.round(n*100)/100):'0'};
  return {raw:line,fullName:fullName.slice(0,160),phone,address,amount:money(values[0]),accumulated:money(values[1]),required:money(values[2]),status,confidence:0,include:fullName.length>=2&&!!phone&&!/^(الاسم|اسم المشترك|رقم الجوال|العنوان|name|phone)(\s|$)/i.test(fullName)}
 }).filter(x=>x.raw)
}
function closeSubscriberOcrReview(){
 const modal=document.getElementById('subscriberOcrModal');if(modal)modal.remove();
}
function renderSubscriberOcrReview(text,confidence){
  const rows=subscriberOcrCandidates.map((c,i)=>'<article class="ocr-review-item"><label class="ocr-select"><input id="ocrInclude'+i+'" type="checkbox" '+(c.include?'checked':'')+'><b>'+t('scanOriginalLine')+' '+(i+1)+'</b></label><small class="ocr-raw">'+esc(c.raw)+'</small><label class="field">'+t('fullName')+'</label><input id="ocrName'+i+'" maxlength="160" value="'+esc(c.fullName)+'"><label class="field">'+t('phone')+'</label><input id="ocrPhone'+i+'" type="tel" maxlength="60" value="'+esc(c.phone)+'"><label class="field">'+t('address')+'</label><input id="ocrAddress'+i+'" maxlength="500" value="'+esc(c.address)+'"><div class="form-grid"><div><label class="field">'+t('amount')+'</label><input id="ocrAmount'+i+'" type="number" min="0" step="0.01" value="'+esc(c.amount)+'"></div><div><label class="field">'+t('accumulated')+'</label><input id="ocrAccumulated'+i+'" type="number" min="-1000000000000" step="0.01" value="'+esc(c.accumulated)+'"></div><div><label class="field">'+t('requiredItems')+'</label><input id="ocrRequired'+i+'" type="text" maxlength="1200" value="'+esc(c.required||'')+'"></div><div class="subscriber-field-wide"><label class="field">'+t('powerStatus')+'</label><select id="ocrStatus'+i+'"><option value="active" '+(c.status==='active'?'selected':'')+'>'+t('activeStatus')+'</option><option value="disconnected" '+(c.status==='disconnected'?'selected':'')+'>'+t('disconnected')+'</option></select></div></div></article>').join('');
 const modal=document.createElement('div');modal.id='subscriberOcrModal';modal.className='modal-backdrop';
 modal.innerHTML='<div class="modal-panel ocr-review-panel"><h2>'+t('scanTitle')+'</h2><p class="hint">'+t('scanHint')+'</p><p class="badge">'+t('scanConfidence')+': '+Math.max(0,Math.min(100,Number(confidence)||0))+'%</p><div class="ocr-review-list">'+rows+'</div><div class="toolbar"><button class="primary" onclick="addSubscriberOcrCandidates()">'+t('scanAdd')+'</button><button onclick="closeSubscriberOcrReview()">'+t('scanCancel')+'</button></div></div>';
 app.appendChild(modal)
}
function addSubscriberOcrCandidates(){
 const selected=[];
 for(let i=0;i<subscriberOcrCandidates.length;i++){
  const check=document.getElementById('ocrInclude'+i);if(!check||!check.checked)continue;
  const fullName=document.getElementById('ocrName'+i).value.trim();
  const phone=normalizeSubscriberPhone(document.getElementById('ocrPhone'+i).value.trim());
  const address=document.getElementById('ocrAddress'+i).value.trim();
  const amount=Number(document.getElementById('ocrAmount'+i).value||0);
  const accumulated=Number(document.getElementById('ocrAccumulated'+i).value||0);
  const required=document.getElementById('ocrRequired'+i).value.trim().slice(0,1200);
  const status=document.getElementById('ocrStatus'+i).value==='disconnected'?'disconnected':'active';
  if(!fullName){alert(t('requiredName'));return}
  if(!Number.isFinite(amount)||amount<0||amount>1e12||!Number.isFinite(accumulated)||Math.abs(accumulated)>1e12){alert(t('invalidAmount'));return}
  selected.push({fullName,phone,address,amount:Math.round(amount*100)/100,accumulated:Math.round(accumulated*100)/100,required,status})
 }
 if(!selected.length){closeSubscriberOcrReview();return}
 const existingPhones=new Set(data.subscribers.map(c=>normalizeSubscriberPhone(c.phone)).filter(Boolean));
 let added=0,duplicates=0,now=Date.now();
 selected.forEach(c=>{
  const normalizedPhone=normalizeSubscriberPhone(c.phone);
  if(normalizedPhone&&existingPhones.has(normalizedPhone)){duplicates++;return}
  if(normalizedPhone)existingPhones.add(normalizedPhone);
  data.subscribers.unshift({id:makeId(),...c,required:'',notes:'',created:now,updated:now});added++
 });
 closeSubscriberOcrReview();persist();subscriberSearch='';subscriberFilter='all';view='subscribers';render();
 if(duplicates)alert((data.lang==='ar'?'تم تجاوز ':'Skipped ')+duplicates+(data.lang==='ar'?' سجلات مكررة. أضيف ':' duplicate records. Added ')+added)
}
window.onSubscriberOcrStarted=function(){
 if(view!=='subscribers')return;
 closeSubscriberOcrReview();
 const modal=document.createElement('div');modal.id='subscriberOcrProgress';modal.className='modal-backdrop';
 modal.innerHTML='<div class="modal-panel"><h2>'+t('scanProgress')+'</h2><p class="muted">'+t('scanHint')+'</p></div>';app.appendChild(modal)
};
window.onSubscriberOcrResult=function(text,confidence){
 if(view!=='subscribers')return;
 const progress=document.getElementById('subscriberOcrProgress');if(progress)progress.remove();
 subscriberOcrCandidates=parseSubscriberOcrText(text);
 if(!subscriberOcrCandidates.length){alert(t('scanNoText'));return}
 renderSubscriberOcrReview(text,confidence)
};
window.onSubscriberOcrError=function(){
 const progress=document.getElementById('subscriberOcrProgress');if(progress)progress.remove();
 if(view==='subscribers')alert(t('scanError'))
};
function subscribers(){
 let active=data.subscribers.filter(c=>c.status==='active').length,disconnected=data.subscribers.length-active,total=data.subscribers.reduce((sum,c)=>sum+Number(c.accumulated||0),0);
 app.innerHTML='<header>'+backBtn("view='home';render()")+'<h2>'+t('subscriberTitle')+'</h2></header><p class="muted">'+t('subscriberHint')+'</p><div class="stats"><div class="stat"><b>'+data.subscribers.length+'</b><small>'+t('totalSubscribers')+'</small></div><div class="stat"><b>'+active+'</b><small>'+t('activeStatus')+'</small></div><div class="stat"><b>'+formatMoney(total)+'</b><small>'+t('totalAccumulated')+'</small></div></div><div class="toolbar"><button class="primary" onclick="newSubscriber()">＋ '+t('addSubscriber')+'</button><button onclick="captureSubscriberScan()">▣ '+t('captureScan')+'</button><button onclick="pickSubscriberScan()">▤ '+t('chooseScan')+'</button><button onclick="exportSubscribersCsv()">'+t('exportSubscribers')+'</button></div><p class="hint">'+t('csvPrivacyHint')+'</p><input id="subscriberSearch" placeholder="'+t('searchSubscribers')+'" value="'+esc(subscriberSearch)+'"><div class="chips">'+['all','active','disconnected'].map(k=>'<button class="'+(subscriberFilter===k?'active':'')+'" data-filter="'+k+'" onclick="setSubscriberFilter(this.dataset.filter)">'+t(k==='all'?'allStatuses':k==='active'?'activeStatus':'disconnected')+'</button>').join('')+'</div><div class="hint">'+disconnected+' · '+t('disconnected')+'</div><div id="subscriberResults" class="subscriber-grid">' + subscriberCards() + '</div>';
 let searchTimer=null;
 document.getElementById('subscriberSearch').oninput=e=>{
  subscriberSearch=e.target.value;
  clearTimeout(searchTimer);
  searchTimer=setTimeout(()=>{const grid=document.getElementById('subscriberResults');if(grid)grid.innerHTML=subscriberCards()},120);
 }
}
function subscriberCards(){
 let q=subscriberSearch.toLocaleLowerCase(),list=data.subscribers.filter(c=>(subscriberFilter==='all'||c.status===subscriberFilter)&&[c.fullName,c.address,c.phone,c.required,c.notes].join(' ').toLocaleLowerCase().includes(q)).sort((a,b)=>a.fullName.localeCompare(b.fullName));
 return list.map(c=>'<article class="subscriber-card"><div class="subscriber-card-head"><div><b>'+esc(c.fullName)+'</b><small>'+esc(c.address||'—')+'</small></div><span class="status-pill '+(c.status==='active'?'status-active':'status-disconnected')+'">'+t(c.status==='active'?'activeStatus':'disconnected')+'</span></div><div class="subscriber-facts"><div><small>'+t('phone')+'</small><b>'+(c.phone?'<button class="phone-number" data-id="'+c.id+'" onclick="dialSubscriber(this.dataset.id)">'+esc(c.phone)+'　☎</button>':'—')+'</b></div><div><small>'+t('amount')+'</small><b>'+formatMoney(c.amount)+'</b></div><div><small>'+t('accumulated')+'</small><b>'+formatMoney(c.accumulated)+'</b></div></div><div class="subscriber-card-detail"><small>'+t('requiredItems')+'</small><p>'+esc(c.required||'—')+'</p><small>'+t('subscriberNotes')+'</small><p>'+esc(c.notes||'—')+'</p></div><div class="subscriber-actions"><button data-id="'+c.id+'" onclick="editSubscriber(this.dataset.id)">'+t('edit')+'</button><button data-id="'+c.id+'" onclick="toggleSubscriberStatus(this.dataset.id)">'+t(c.status==='active'?'disconnectAction':'activateAction')+'</button><button class="danger" data-id="'+c.id+'" onclick="deleteSubscriber(this.dataset.id)">× '+t('del')+'</button></div></article>').join('')+(list.length?'':'<div class="empty">'+t('noSubscribers')+'</div>');
}

function exportSubscribersCsv(){
 const headers=data.lang==='ar'?['الاسم الكامل','العنوان','رقم الجوال','المبلغ','المتراكم','حالة الكهرباء','المطلوب','ملاحظات']:['Full name','Address','Mobile','Amount','Accumulated','Electricity status','Required','Notes'];
 const rows=[headers,...data.subscribers.map(c=>[c.fullName,c.address,c.phone,c.amount,c.accumulated,c.status==='active'?(data.lang==='ar'?'فعال':'Active'):(data.lang==='ar'?'مفصول':'Disconnected'),c.required||'',c.notes||''])];
 const csv='\uFEFF'+rows.map(row=>row.map(csvCell).join(',')).join('\r\n');
 if(window.NoteDevice&&NoteDevice.saveTextFile)NoteDevice.saveTextFile('Note-subscribers.csv','text/csv',csv);else if(window.NoteDevice&&NoteDevice.share)NoteDevice.share(csv)
}
function results(){let q=search.toLocaleLowerCase();let list=data.notes.filter(n=>{
if(filter==='trash'?!n.deleted:n.deleted)return false;
if(filter==='archive'?!n.archived:filter!=='trash'&&n.archived)return false;
if(filter==='fav'&&!n.fav)return false;
if(filter==='pinned'&&!n.pin)return false;
if(['notes','journal','tasks'].includes(filter)&&n.type!==filter)return false;
if(filter==='reminders'&&(!n.reminder||n.reminder<=Date.now()))return false;
if(filter.startsWith('tag:')&&n.tag!==filter.slice(4))return false;
if(filter.startsWith('day:')&&dateKey(n.created||n.updated)!==filter.slice(4)&&dateKey(n.reminder)!==filter.slice(4))return false;
return [n.title,n.tag,...(n.locked?[]:[n.body,...(n.tasks||[]).map(x=>x.text)])].join(' ').toLocaleLowerCase().includes(q)
});
list.sort((a,b)=>Number(b.pin)-Number(a.pin)||(data.sort==='old'?a.updated-b.updated:data.sort==='az'?(a.title||'').localeCompare(b.title||''):b.updated-a.updated));
document.getElementById('results').innerHTML=list.length?'<div class="cards">'+list.map(n=>'<button class="note-card" style="'+(n.color?'background:'+n.color+';':'')+'" onclick="openNote(\''+n.id+'\')"><small>'+esc(t(n.type))+' '+(n.pin?' · ★':'')+(n.fav?' ♥':'')+'</small><h3>'+esc(n.title||t('untitled'))+'</h3><div class="preview">'+(n.locked?esc(t('lockedPreview')):esc(n.type==='tasks'?(n.tasks||[]).map(x=>(x.done?'✓ ':'○ ')+x.text).join('\n'):n.body))+'</div><div class="meta">'+(n.locked?'<span class="badge">'+t('lockNote')+'</span>':'')+(n.tag?'<span>'+esc(n.tag)+'</span>':'')+'<span>'+new Date(n.updated).toLocaleDateString(data.lang)+'</span>'+(n.reminder?'<span>◷ '+new Date(n.reminder).toLocaleString(data.lang)+'</span>':'')+(n.images?.length?'<span>▧ '+n.images.length+'</span>':'')+(n.audio?.length?'<span>♫ '+n.audio.length+'</span>':'')+'</div></button>').join('')+'</div>':'<div class="empty"><h2>'+t('empty')+'</h2>'+t('start')+'</div>'+(filter==='trash'&&list.length?btn('clearTrash','clearTrash()','danger'):'')
}
function newNote(){showNewMenu()}
function showNewMenu(){let menu=document.createElement('div');menu.id='newMenu';menu.className='modal-backdrop';menu.onclick=closeNewMenu;menu.innerHTML='<div class="modal-panel" onclick="event.stopPropagation()"><h2>'+t('templates')+'</h2><div class="template-grid">'+['blank','daily','meeting','study','ideas','tasks'].map(k=>'<button data-template="'+k+'" onclick="createNote(this.dataset.template)">'+t(k+'Template')+'</button>').join('')+'</div><div class="toolbar">'+btn('cancel','closeNewMenu()')+'</div></div>';app.appendChild(menu)}
function closeNewMenu(){let menu=document.getElementById('newMenu');if(menu)menu.remove()}
function createNote(template){
 let now=Date.now(),date=new Date(now).toLocaleDateString(data.lang,{weekday:'long',year:'numeric',month:'long',day:'numeric'});
 let n={id:now.toString(36)+Math.random().toString(36).slice(2,8),title:'',body:'',tag:'',type:filter==='journal'||filter==='tasks'?filter:'notes',tasks:[],images:[],audio:[],fav:false,pin:false,archived:false,deleted:false,locked:false,priority:'normal',created:now,updated:now,reminder:0,repeat:'none',color:''};
 if(template==='daily'){n.type='journal';n.title=date;n.tag=data.lang==='ar'?'يوميات':'Journal';n.body=data.lang==='ar'?'المزاج اليوم:\n\nأهم ما حدث:\n\nأفكار أريد تذكرها:\n\nشيء أنا ممتن له:':'Mood today:\n\nWhat happened:\n\nThoughts to remember:\n\nSomething I am grateful for:'}
 if(template==='meeting'){n.title=data.lang==='ar'?'اجتماع جديد':'New meeting';n.tag=data.lang==='ar'?'اجتماعات':'Meetings';n.body=data.lang==='ar'?'جدول الأعمال:\n\nملاحظات الاجتماع:\n\nالقرارات:\n\nالمهام المطلوبة:':'Agenda:\n\nMeeting notes:\n\nDecisions:\n\nAction items:'}
 if(template==='study'){n.title=data.lang==='ar'?'ملاحظات دراسة':'Study notes';n.tag=data.lang==='ar'?'دراسة':'Study';n.body=data.lang==='ar'?'الموضوع:\n\nالنقاط الرئيسية:\n\nالأسئلة:\n\nالملخص:':'Topic:\n\nKey points:\n\nQuestions:\n\nSummary:'}
 if(template==='ideas'){n.title=data.lang==='ar'?'فكرة جديدة':'New idea';n.tag=data.lang==='ar'?'أفكار':'Ideas';n.body=data.lang==='ar'?'الفكرة:\n\nلماذا هي مهمة؟:\n\nالخطوة التالية:':'Idea:\n\nWhy it matters:\n\nNext step:'}
 if(template==='tasks'){n.type='tasks';n.title=data.lang==='ar'?'قائمة مهام':'Task list';n.tag=data.lang==='ar'?'مهام':'Tasks'}
 data.notes.push(n);draft=n;view='edit';persist();render()
}
function openNote(id){let note=data.notes.find(n=>n.id===id);if(!note)return;if(note.locked){showNoteUnlock(id);return}draft=note;view='edit';render()}
function showNoteUnlock(id){if(!window.NoteDevice||!NoteDevice.hasPin||!NoteDevice.hasPin()){alert(t('pinHint'));return}window.pendingNoteUnlockId=id;let modal=document.createElement('div');modal.id='noteUnlockModal';modal.className='modal-backdrop';modal.innerHTML='<div class="modal-panel"><h2>'+t('notePinTitle')+'</h2><input id="noteUnlockPin" type="password" inputmode="numeric" maxlength="12" placeholder="••••"><p id="noteUnlockError" class="danger"></p><div class="toolbar"><button class="primary" onclick="verifyNoteUnlock()">'+(data.lang==='ar'?'فتح':'Unlock')+'</button>'+btn('cancel','cancelNoteUnlock()')+'</div></div>';app.appendChild(modal);let input=document.getElementById('noteUnlockPin');input.focus();input.onkeydown=e=>{if(e.key==='Enter')verifyNoteUnlock()}}
function verifyNoteUnlock(){let pin=document.getElementById('noteUnlockPin')?.value||'';if(window.NoteDevice&&NoteDevice.verifyPin&&NoteDevice.verifyPin(pin)){let id=window.pendingNoteUnlockId;window.pendingNoteUnlockId=null;cancelNoteUnlock();let note=data.notes.find(n=>n.id===id&&!n.deleted);if(note){draft=note;view='edit';render()}}else{let e=document.getElementById('noteUnlockError');if(e)e.textContent=t('pinWrong')}}
function cancelNoteUnlock(){let modal=document.getElementById('noteUnlockModal');if(modal)modal.remove();window.pendingNoteUnlockId=null}
function toggleNoteLock(){if(!window.NoteDevice||!NoteDevice.hasPin||!NoteDevice.hasPin()){alert(t('pinHint'));return}draft.locked=!draft.locked;save();if(draft.locked){view='home';render()}else render()}
function openNoteFromReminder(id){if(!storageReady||storageFailure||!unlocked){window.pendingReminderNoteId=id;if(storageReady)render();return}window.pendingReminderNoteId=null;openNote(id)}
function createSharedNote(text){
 let now=Date.now(),note={id:now.toString(36)+Math.random().toString(36).slice(2,8),title:t('sharedNote'),body:String(text||''),tag:'',type:'notes',tasks:[],images:[],audio:[],fav:false,pin:false,archived:false,deleted:false,locked:false,priority:'normal',created:now,updated:now,reminder:0,repeat:'none',color:''};
 data.notes.push(note);draft=note;view='edit';window.lastIncomingShareAt=Date.now();persist();render()
}
function attachSharedImages(images){
 let valid=(Array.isArray(images)?images:[]).filter(x=>typeof x==='string'&&x.startsWith('data:image/')).slice(0,5);
 if(!valid.length)return;
 if(!draft||view!=='edit'||!window.lastIncomingShareAt||Date.now()-window.lastIncomingShareAt>5000){
  let now=Date.now();draft={id:now.toString(36)+Math.random().toString(36).slice(2,8),title:t('sharedImages'),body:'',tag:'',type:'notes',tasks:[],images:[],audio:[],fav:false,pin:false,archived:false,deleted:false,locked:false,priority:'normal',created:now,updated:now,reminder:0,repeat:'none',color:''};
  data.notes.push(draft);view='edit';
 }
 draft.images=(draft.images||[]).concat(valid).slice(0,8);window.lastIncomingShareAt=0;save();render()
}
window.receiveSharedImages=function(images){if(!Array.isArray(images)||!images.length)return;if(!storageReady||storageFailure||!unlocked){window.pendingSharedImages=(window.pendingSharedImages||[]).concat(images).slice(0,10);if(storageReady)render();return}attachSharedImages(images)};
window.receiveNewNote=function(){if(!storageReady||storageFailure||!unlocked){window.pendingNewNote=true;if(storageReady)render();return}createNote('blank')};
function receiveSharedText(text){if(!text)return;if(!storageReady||storageFailure||!unlocked){window.pendingSharedText=String(text);if(storageFailure)render();else if(storageReady)render();return}createSharedNote(text)}
function tryOpenPendingReminder(){
 if(!storageReady||storageFailure||!unlocked)return;
 if(window.pendingReminderNoteId){let id=window.pendingReminderNoteId;window.pendingReminderNoteId=null;openNoteFromReminder(id);return}
 if(window.pendingSharedText){let shared=window.pendingSharedText;window.pendingSharedText=null;createSharedNote(shared)}
 if(window.pendingSharedImages&&window.pendingSharedImages.length){let images=window.pendingSharedImages;window.pendingSharedImages=[];attachSharedImages(images)}
 if(window.pendingNewNote){window.pendingNewNote=false;createNote('blank')}
}
function save(skipReminderSchedule=false){
 const note=draft;if(!note)return;
 note.updated=Date.now();
 if(saveTimer)clearTimeout(saveTimer);
 let status=document.getElementById('saveStatus');if(status)status.textContent=t('saving');
 saveTimer=setTimeout(()=>{
  saveTimer=null;
  if(!persist())return;
  if(!skipReminderSchedule&&note.reminder>Date.now()&&window.NoteDevice&&NoteDevice.scheduleReminder&&(!NoteDevice.notificationsEnabled||NoteDevice.notificationsEnabled()))
   NoteDevice.scheduleReminder(note.id,note.title||t('untitled'),(note.body||(note.tasks||[]).map(x=>x.text).join(', ')).slice(0,120),note.reminder,note.repeat||'none');
  if(status&&status.isConnected)status.textContent=t('saved');
 },280);
}
function flushPendingSave(){if(saveTimer){clearTimeout(saveTimer);saveTimer=null;if(persist()){let status=document.getElementById('saveStatus');if(status)status.textContent=t('saved')}}if(bookSaveTimer)flushNotebookChanges()}
window.flushPendingSave=flushPendingSave;
function editorBack(){if(recording){stopAudio();return}view='home';render()}
function editor(){let n=draft;
app.innerHTML='<header>'+backBtn('editorBack()')+'<small id="saveStatus">'+t('saved')+'</small></header><label class="field">'+t('title')+'</label><input id="title" maxlength="300" value="'+esc(n.title)+'" placeholder="'+t('untitled')+'"><div class="row"><div><label class="field">'+t('type')+'</label><select id="type">'+['notes','journal','tasks'].map(k=>'<option value="'+k+'" '+(n.type===k?'selected':'')+'>'+t(k)+'</option>').join('')+'</select></div><div><label class="field">'+t('tag')+'</label><input id="tag" maxlength="100" value="'+esc(n.tag)+'" placeholder="'+t('noCategory')+'"></div></div><div class="row"><div><label class="field">'+t('priority')+'</label><select id="priority">'+['low','normal','high'].map(k=>'<option value="'+k+'" '+(n.priority===k?'selected':'')+'>'+t(k)+'</option>').join('')+'</select></div><div><label class="field">'+t('color')+'</label><select id="noteColor">'+['',' #f5dfbd','#d7e9f5','#dcebd9','#f2dce6','#e6def6','#f5e8a9'].map((c,i)=>'<option value="'+c.trim()+'" '+(n.color===c.trim()?'selected':'')+'>'+(i===0?t('chooseColor'):['',data.lang==='ar'?'رملي':'Sand',data.lang==='ar'?'أزرق':'Blue',data.lang==='ar'?'أخضر':'Green',data.lang==='ar'?'وردي':'Pink',data.lang==='ar'?'بنفسجي':'Purple',data.lang==='ar'?'أصفر':'Yellow'][i])+'</option>').join('')+'</select></div></div><div id="contentArea"></div><section class="section"><label class="field">'+t('reminder')+'</label><div class="row"><input class="fit" id="reminderTime" type="datetime-local" value="'+(n.reminder?localDate(n.reminder):'')+'"><button class="primary fit" onclick="saveReminder()">'+t('setReminder')+'</button></div><label class="field">'+t('repeat')+'</label><select id="reminderRepeat"><option value="none">'+t('noRepeat')+'</option><option value="daily">'+t('daily')+'</option><option value="weekly">'+t('weekly')+'</option><option value="monthly">'+t('monthly')+'</option></select><small>'+ (n.reminder?new Date(n.reminder).toLocaleString(data.lang):t('noReminder'))+'</small></section><section class="section"><label class="field">'+t('attachments')+'</label><div class="toolbar">'+btn('addPhoto','pickPhoto()')+btn('draw','openDrawing()')+btn('record','startAudio()')+btn('pdf','printNote()')+'</div><div id="attachmentsView"></div></section><div class="toolbar">'+btn(n.fav?'unfavorite':'favorite',"toggle('fav')")+btn(n.pin?'unpin':'pin',"toggle('pin')")+btn(n.locked?'unlockNote':'lockNote','toggleNoteLock()')+btn('duplicate','duplicateNote()')+btn('share','shareNote()')+btn('exportText','exportText()')+(n.deleted?btn('restore',"toggle('deleted');view='home';render()")+btn('erase','erase()','danger'):btn(n.archived?'unarchive':'move',"toggle('archived');view='home';render()")+btn('del',"moveToTrash()",'danger'))+'</div>';
['title','tag'].forEach(k=>document.getElementById(k).oninput=e=>{n[k]=e.target.value;save()});
document.getElementById('type').onchange=e=>{n.type=e.target.value;save();renderEditorContent()};document.getElementById('reminderRepeat').value=n.repeat||'none';document.getElementById('reminderRepeat').onchange=e=>{n.repeat=e.target.value;save()};
document.getElementById('priority').onchange=e=>{n.priority=e.target.value;save()};
document.getElementById('noteColor').onchange=e=>{n.color=e.target.value;save()};
renderEditorContent();renderAttachments()
}
function renderEditorContent(){let n=draft,el=document.getElementById('contentArea');
if(n.type!=='tasks'){el.innerHTML='<label class="field">'+t('body')+'</label><div class="toolbar">'+btn('bold',"insertFormat('**','**')")+btn('list',"insertFormat('\\n• ','')")+btn('quote',"insertFormat('\\n> ','')")+btn('dictate','startDictation()')+'</div><textarea id="body" maxlength="250000" placeholder="'+t('body')+'">'+esc(n.body)+'</textarea>';document.getElementById('body').oninput=e=>{n.body=e.target.value;save()};return}
let arr=n.tasks||[];let completed=arr.filter(x=>x.done).length;
el.innerHTML='<section class="section"><div class="row"><b>'+t('tasksProgress')+'</b><span class="fit">'+completed+'/'+arr.length+'</span></div><div style="height:8px;background:var(--line);border-radius:8px;overflow:hidden"><div style="height:8px;background:var(--accent);width:'+(arr.length?completed/arr.length*100:0)+'%"></div></div>'+(arr.length?arr.map((x,i)=>'<div class="task-row"><input type="checkbox" '+(x.done?'checked':'')+' onchange="taskDone('+i+',this.checked)"><span style="'+(x.done?'text-decoration:line-through;color:var(--muted)':'')+'">'+esc(x.text)+'</span><button class="fit" onclick="removeTask('+i+')">×</button></div>').join(''):'<p class="muted">'+t('noTasks')+'</p>')+'<div class="divider"></div><div class="row"><input id="taskInput" maxlength="1000" placeholder="'+t('task')+'"><button class="primary fit" onclick="addTask()">'+t('addTask')+'</button></div></section>';
let inp=document.getElementById('taskInput');inp.onkeydown=e=>{if(e.key==='Enter')addTask()}
}
function insertFormat(a,b){a=a.replace(/\\n/g,'\n');b=b.replace(/\\n/g,'\n');let el=document.getElementById('body');if(!el)return;let s=el.selectionStart,e=el.selectionEnd,v=el.value;el.value=v.slice(0,s)+a+v.slice(s,e)+b;el.focus();el.selectionStart=s+a.length;el.selectionEnd=e+a.length;draft.body=el.value;save()}
function addTask(){let el=document.getElementById('taskInput'),v=el.value.trim();if(v){draft.tasks.push({text:v,done:false});save();renderEditorContent()}}
function taskDone(i,v){draft.tasks[i].done=v;save();renderEditorContent()}
function removeTask(i){draft.tasks.splice(i,1);save();renderEditorContent()}
function renderAttachments(){let n=draft,el=document.getElementById('attachmentsView');if(!el)return;el.innerHTML=(n.images?.length?'<div class="gallery">'+n.images.map((x,i)=>'<div><img class="photo" src="'+x+'" alt="attachment" onclick="previewImage('+i+')"><button onclick="removeImage('+i+')">× '+t('remove')+'</button></div>').join('')+'</div>':'')+(n.audio?.length?n.audio.map((x,i)=>'<div class="audio-item"><audio controls src="'+x+'"></audio><button onclick="removeAudio('+i+')">× '+t('remove')+'</button></div>').join(''):'')+(recording?'<p class="badge">'+t('recording')+'</p><button class="primary" onclick="stopAudio()">'+t('stop')+'</button>':'')}
function pickPhoto(){if((draft.images||[]).length>=8){alert(t('attachmentsLimit'));return}if(window.NoteDevice&&NoteDevice.pickImage)NoteDevice.pickImage();else alert(t('error'))}
window.onImagePicked=function(src){if(src){draft.images=draft.images||[];if(draft.images.length>=8){alert(t('attachmentsLimit'));return}draft.images.push(src);save();renderAttachments()}}
window.onImageError=function(){alert(t('error'))}
function startDictation(){if(window.NoteDevice&&NoteDevice.startDictation)NoteDevice.startDictation(data.lang)}
window.onDictationResult=function(value){if(!value)return;let el=document.getElementById('body');if(!el)return;let p=el.selectionStart||el.value.length;let left=el.value.slice(0,p),right=el.value.slice(p);let spacer=left&&!/\s$/.test(left)?' ':'';el.value=left+spacer+value+' '+right;el.focus();el.selectionStart=el.selectionEnd=(left+spacer+value+' ').length;draft.body=el.value;save()};
function openDrawing(){if(document.getElementById('drawingModal'))return;let modal=document.createElement('div');modal.id='drawingModal';modal.className='modal-backdrop';modal.innerHTML='<div class="modal-panel"><h2>'+t('draw')+'</h2><canvas id="drawingCanvas" class="drawing-canvas"></canvas><div class="toolbar">'+btn('clearDrawing','clearDrawing()')+btn('saveDrawing','saveDrawing()','primary')+btn('cancel','closeDrawing()')+'</div></div>';app.appendChild(modal);let canvas=document.getElementById('drawingCanvas'),ctx=canvas.getContext('2d');canvas.width=Math.max(700,canvas.clientWidth*2);canvas.height=680;ctx.fillStyle='#fff';ctx.fillRect(0,0,canvas.width,canvas.height);ctx.strokeStyle='#17201f';ctx.lineWidth=5;ctx.lineCap='round';ctx.lineJoin='round';let down=false;const point=e=>{let r=canvas.getBoundingClientRect();return {x:(e.clientX-r.left)*canvas.width/r.width,y:(e.clientY-r.top)*canvas.height/r.height}};canvas.addEventListener('pointerdown',e=>{down=true;canvas.setPointerCapture(e.pointerId);let p=point(e);ctx.beginPath();ctx.moveTo(p.x,p.y)});canvas.addEventListener('pointermove',e=>{if(!down)return;let p=point(e);ctx.lineTo(p.x,p.y);ctx.stroke()});['pointerup','pointercancel','lostpointercapture'].forEach(k=>canvas.addEventListener(k,()=>{down=false}))}
function clearDrawing(){let canvas=document.getElementById('drawingCanvas');if(!canvas)return;let ctx=canvas.getContext('2d');ctx.clearRect(0,0,canvas.width,canvas.height);ctx.fillStyle='#fff';ctx.fillRect(0,0,canvas.width,canvas.height)}
function closeDrawing(){let modal=document.getElementById('drawingModal');if(modal)modal.remove()}
function saveDrawing(){let canvas=document.getElementById('drawingCanvas');if(!canvas)return;draft.images=draft.images||[];if(draft.images.length>=8){alert(t('attachmentsLimit'));return}draft.images.push(canvas.toDataURL('image/png'));save();closeDrawing();renderAttachments()}
function previewImage(i){let src=draft.images[i];app.innerHTML='<header>'+backBtn("view='edit';render()")+'</header><img src="'+src+'" style="width:100%;border-radius:16px;margin-top:20px" alt="'+t('imagePreview')+'">';view='image'}
function removeImage(i){draft.images.splice(i,1);save();renderAttachments()}
function startAudio(){if((draft.audio||[]).length>=4){alert(t('attachmentsLimit'));return}if(!window.NoteDevice||!NoteDevice.startRecording){alert(t('error'));return}recording=true;renderAttachments();NoteDevice.startRecording()}
function stopAudio(){if(window.NoteDevice&&NoteDevice.stopRecording)NoteDevice.stopRecording()}
window.onAudioSaved=function(src){recording=false;if(src){draft.audio=draft.audio||[];if(draft.audio.length<4)draft.audio.push(src);else alert(t('attachmentsLimit'));save()}renderAttachments()}
window.onAudioError=function(){recording=false;renderAttachments();alert(t('error'))}
function removeAudio(i){draft.audio.splice(i,1);save();renderAttachments()}
function toggle(k){draft[k]=!draft[k];save();render()}
function moveToTrash(){if(confirm(t('confirm'))){if(draft.reminder&&window.NoteDevice)NoteDevice.cancelReminder(draft.id);draft.reminder=0;draft.deleted=true;draft.archived=false;save();view='home';render()}}
function erase(){if(confirm(t('confirm'))){if(draft.reminder&&window.NoteDevice)NoteDevice.cancelReminder(draft.id);data.notes=data.notes.filter(n=>n.id!==draft.id);persist();view='home';render()}}
function clearTrash(){if(confirm(t('trashAsk'))){data.notes.filter(n=>n.deleted&&n.reminder).forEach(n=>{if(window.NoteDevice)NoteDevice.cancelReminder(n.id)});data.notes=data.notes.filter(n=>!n.deleted);persist();render()}}
function duplicateNote(){let copy=JSON.parse(JSON.stringify(draft));copy.id=Date.now().toString(36)+Math.random().toString(36).slice(2,7);copy.title=(copy.title||t('untitled'))+' ('+(data.lang==='ar'?'نسخة':'copy')+')';copy.created=Date.now();copy.updated=Date.now();copy.reminder=0;copy.locked=false;data.notes.push(copy);persist();draft=copy;render()}
function notePlain(){return (draft.title||t('untitled'))+'\n\n'+(draft.body||'')+'\n\n'+(draft.tasks||[]).map(x=>(x.done?'✓ ':'□ ')+x.text).join('\n')}
function shareNote(){if(window.NoteDevice&&NoteDevice.share)NoteDevice.share(notePlain())}
function exportText(){if(window.NoteDevice&&NoteDevice.saveTextFile)NoteDevice.saveTextFile((draft.title||'Note')+'.txt','text/plain',notePlain());else if(window.NoteDevice&&NoteDevice.share)NoteDevice.share(notePlain())}
function printNote(){let body=draft.type==='tasks'?(draft.tasks||[]).map(x=>'<p>'+(x.done?'✓ ':'□ ')+esc(x.text)+'</p>').join(''):esc(draft.body||'').replace(/\n/g,'<br>');let imgs=(draft.images||[]).map(x=>'<img style="max-width:100%;max-height:500px" src="'+x+'">').join('');let html='<html><meta charset="utf-8"><body style="font:16px sans-serif;padding:28px;line-height:1.7"><h1>'+esc(draft.title||t('untitled'))+'</h1><p>'+esc(draft.tag)+'</p><hr>'+body+imgs+'</body></html>';if(window.NoteDevice&&NoteDevice.printNote)NoteDevice.printNote(draft.title||'Note',html);else alert(t('error'))}
function scheduleCurrentReminder(ts){if(!draft)return;let message=(draft.body||(draft.tasks||[]).map(x=>x.text).join(', ')).slice(0,120);if(window.NoteDevice&&NoteDevice.scheduleReminder&&NoteDevice.scheduleReminder(draft.id,draft.title||t('untitled'),message,ts,draft.repeat||'none')===false){alert(t('error'));return}alert(t('reminderSaved'));render()}
function saveReminder(){let v=document.getElementById('reminderTime').value;if(!v){if(window.NoteDevice)NoteDevice.cancelReminder(draft.id);draft.reminder=0;draft.repeat='none';window.pendingReminderData=null;save();alert(t('reminderOff'));render();return}let ts=new Date(v).getTime();if(!Number.isFinite(ts)||ts<=Date.now()){alert(t('past'));return}draft.reminder=ts;draft.repeat=document.getElementById('reminderRepeat').value||'none';save(true);if(window.NoteDevice&&NoteDevice.notificationsEnabled&&!NoteDevice.notificationsEnabled()){window.pendingReminderData={id:draft.id,ts:ts};NoteDevice.requestNotifications();return}scheduleCurrentReminder(ts)}
window.onNotificationPermissionResult=function(granted){let imported=window.pendingImportedReminders;window.pendingImportedReminders=null;if(imported){if(granted&&window.NoteDevice){imported.forEach(n=>NoteDevice.scheduleReminder(n.id,n.title||t('untitled'),(n.body||(n.tasks||[]).map(x=>x.text).join(', ')).slice(0,120),n.reminder,n.repeat||'none'))}else alert(t('permissionDenied'))}let pending=window.pendingReminderData;window.pendingReminderData=null;if(pending){if(granted&&draft&&draft.id===pending.id){scheduleCurrentReminder(pending.ts)}else{alert(t('permissionDenied'));render()}}}
function localDate(ts){let d=new Date(ts);d.setMinutes(d.getMinutes()-d.getTimezoneOffset());return d.toISOString().slice(0,16)}
function settings(){app.innerHTML='<header>'+backBtn("view='home';render()")+'<h2>'+t('settings')+'</h2></header><section class="section"><label class="field">'+t('language')+'</label><select id="lang"><option value="ar">العربية</option><option value="en">English</option></select><div class="task-row"><input id="dark" type="checkbox" '+(data.dark?'checked':'')+'><label for="dark">'+t('dark')+'</label></div><label class="field">'+t('fontSize')+'</label><select id="fontSize">'+[14,15,16,17,18,19,20].map(x=>'<option '+(data.fontSize===x?'selected':'')+'>'+x+'</option>').join('')+'</select><label class="field">'+t('accentLabel')+'</label><select id="accent"><option value="#147762">'+(data.lang==='ar'?'أخضر':'Forest')+'</option><option value="#3564a8">'+(data.lang==='ar'?'أزرق':'Ocean')+'</option><option value="#9a4f79">'+(data.lang==='ar'?'وردي':'Berry')+'</option><option value="#b56a28">'+(data.lang==='ar'?'برتقالي':'Amber')+'</option><option value="#6553a6">'+(data.lang==='ar'?'بنفسجي':'Violet')+'</option><option value="#9a742e">'+(data.lang==='ar'?'ذهبي':'Gold')+'</option></select></section><section class="section"><h3>'+t('security')+'</h3><p class="hint">'+t('pinHint')+'</p>'+(window.NoteDevice&&NoteDevice.hasPin&&NoteDevice.hasPin()?'<label class="field">'+t('currentPin')+'</label><input id="currentPin" type="password" inputmode="numeric" maxlength="12" placeholder="••••">':'')+'<label class="field">'+t('pinCode')+'</label><input id="pinValue" type="password" inputmode="numeric" maxlength="12" placeholder="••••"><label class="field">'+t('confirmPin')+'</label><input id="pinConfirm" type="password" inputmode="numeric" maxlength="12" placeholder="••••"><div class="toolbar">'+btn('pinSet','setPin()','primary')+btn('pinRemove','removePin()')+btn('lockNow','lockNow()')+'</div></section><section class="section"><h3>'+t('backup')+'</h3><div class="toolbar">'+btn('backup','backup()','primary')+btn('exportAll','exportAllNotes()')+btn('exportTasksCsv','exportTasksCsv()')+btn('printAll','printAllNotes()')+btn('import',"document.getElementById('file').click()")+'</div><input type="file" id="file" accept=".json,application/json" hidden><p class="hint">'+(data.lang==='ar'?'احتفظ بملف النسخة الاحتياطية في مكان آمن.':'Keep your backup file somewhere safe.')+'</p></section><section class="section"><h3>'+t('stats')+'</h3><p>'+data.notes.filter(n=>!n.deleted).length+' '+t('notesCount')+'</p><p>'+data.notes.filter(n=>!n.deleted&&n.type==='tasks').reduce((a,n)=>a+n.tasks.length,0)+' '+t('taskCount')+'</p></section>';
let l=document.getElementById('lang');l.value=data.lang;l.onchange=e=>{data.lang=e.target.value;persist();render()};document.getElementById('dark').onchange=e=>{data.dark=e.target.checked;persist();render()};document.getElementById('fontSize').onchange=e=>{data.fontSize=Number(e.target.value);persist();render()};let a=document.getElementById('accent');a.value=data.accent||'#147762';a.onchange=e=>{data.accent=e.target.value;persist();render()};
document.getElementById('file').onchange=async e=>{let f=e.target.files[0];if(!f)return;try{await restoreBackupFromFile(f,false)}finally{e.target.value=''}}
}
function verifyCurrentPin(){if(!window.NoteDevice||!NoteDevice.hasPin||!NoteDevice.hasPin())return true;let current=document.getElementById('currentPin')?.value||'';if(!NoteDevice.verifyPin(current)){alert(t('pinWrong'));return false}return true}
function setPin(){let p=document.getElementById('pinValue').value,confirmValue=document.getElementById('pinConfirm').value;if(!verifyCurrentPin())return;if(!/^\d{4,12}$/.test(p)){alert(t('pinHint'));return}if(p!==confirmValue){alert(t('confirmPin'));return}if(!window.NoteDevice||!NoteDevice.setPin||!NoteDevice.setPin(p)){alert(t('error'));return}alert(t('pinOk'));unlocked=true;if(NoteDevice.setSecureScreen)NoteDevice.setSecureScreen(false);render()}
function removePin(){if(!verifyCurrentPin())return;if(window.NoteDevice&&NoteDevice.clearPin&&NoteDevice.clearPin()){data.notes.forEach(n=>n.locked=false);persist();alert(t('pinOff'));unlocked=true;render()}}
function lockNow(){if(window.NoteDevice&&NoteDevice.hasPin&&NoteDevice.hasPin()){if(NoteDevice.setSecureScreen)NoteDevice.setSecureScreen(true);unlocked=false;view='home';render()}else alert(t('pinHint'))}
window.onExportSaved=function(ok){alert(ok?(data.lang==='ar'?'تم حفظ الملف':'File saved'):t('error'))};
function csvCell(value){let text=String(value??'');if(text.startsWith('=')||text.startsWith('+')||text.startsWith('-')||text.startsWith('@'))text="'"+text;return '"'+text.replace(/"/g,'""')+'"'}
function exportTasksCsv(){
 const headers=data.lang==='ar'?['قائمة المهام','التصنيف','المهمة','مكتملة','الأولوية','موعد التذكير']:['Task list','Category','Task','Completed','Priority','Reminder'];
 const rows=[headers];
 data.notes.filter(n=>!n.deleted&&!n.locked&&n.type==='tasks').forEach(n=>(n.tasks||[]).forEach(task=>rows.push([n.title,n.tag,task.text,task.done?(data.lang==='ar'?'نعم':'Yes'):(data.lang==='ar'?'لا':'No'),n.priority,n.reminder?new Date(n.reminder).toISOString():''])));
 const csv='\uFEFF'+rows.map(row=>row.map(csvCell).join(',')).join('\r\n');
 if(window.NoteDevice&&NoteDevice.saveTextFile)NoteDevice.saveTextFile('Note-tasks.csv','text/csv',csv);else if(window.NoteDevice&&NoteDevice.share)NoteDevice.share(csv)
}
function allNotesPlain(){return data.notes.filter(n=>!n.deleted).sort((a,b)=>a.created-b.created).map(n=>'# '+(n.title||t('untitled'))+'\n'+new Date(n.created||n.updated).toLocaleString(data.lang)+' · '+t(n.type)+' · '+(n.tag||'')+'\n\n'+(n.locked?t('lockedPreview'):(n.type==='tasks'?(n.tasks||[]).map(x=>(x.done?'✓ ':'□ ')+x.text).join('\n'):(n.body||'')))).join('\n\n--------------------\n\n')}
function exportAllNotes(){let content=allNotesPlain();if(window.NoteDevice&&NoteDevice.saveTextFile)NoteDevice.saveTextFile('Note-all-notes.txt','text/plain',content);else if(window.NoteDevice&&NoteDevice.share)NoteDevice.share(content)}
function printAllNotes(){let items=data.notes.filter(n=>!n.deleted).sort((a,b)=>a.created-b.created);let sections=items.map(n=>{let body=n.locked?'<p>'+esc(t('lockedPreview'))+'</p>':n.type==='tasks'?(n.tasks||[]).map(x=>'<p>'+(x.done?'✓ ':'□ ')+esc(x.text)+'</p>').join(''):esc(n.body||'').replace(/\n/g,'<br>');let imgs=n.locked?'':(n.images||[]).map(x=>'<img style="max-width:100%;max-height:420px" src="'+x+'">').join('');return '<section style="page-break-inside:avoid;margin-bottom:34px"><h2>'+esc(n.title||t('untitled'))+'</h2><small>'+new Date(n.created||n.updated).toLocaleString(data.lang)+' · '+esc(n.tag)+'</small><hr>'+body+imgs+'</section>'}).join('<hr style="margin:30px 0">');let html='<html><meta charset="utf-8"><body style="font:16px sans-serif;padding:28px;line-height:1.7"><h1>'+t('app')+'</h1>'+sections+'</body></html>';if(window.NoteDevice&&NoteDevice.printNote)NoteDevice.printNote('Note-all-notes',html);else alert(t('error'))}
function bytesToBase64(bytes){
 let binary='';
 for(let i=0;i<bytes.length;i+=0x8000)binary+=String.fromCharCode(...bytes.subarray(i,i+0x8000));
 return btoa(binary)
}
function base64ToBytes(value){
 const binary=atob(value),out=new Uint8Array(binary.length);
 for(let i=0;i<binary.length;i++)out[i]=binary.charCodeAt(i);
 return out
}
async function deriveBackupKey(password,salt,iterations,usage){
 const material=await crypto.subtle.importKey('raw',new TextEncoder().encode(password),'PBKDF2',false,['deriveKey']);
 return crypto.subtle.deriveKey({name:'PBKDF2',salt,iterations,hash:'SHA-256'},material,{name:'AES-GCM',length:256},false,[usage])
}
async function encryptBackupObject(object,password){
 if(!window.crypto||!crypto.subtle)throw new Error('crypto unavailable');
 const salt=crypto.getRandomValues(new Uint8Array(16)),iv=crypto.getRandomValues(new Uint8Array(12)),iterations=250000;
 const key=await deriveBackupKey(password,salt,iterations,'encrypt');
 const ciphertext=await crypto.subtle.encrypt({name:'AES-GCM',iv},key,new TextEncoder().encode(JSON.stringify(object)));
 return {format:'note-encrypted-backup',version:1,kdf:'PBKDF2-SHA256',iterations,cipher:'AES-256-GCM',salt:bytesToBase64(salt),iv:bytesToBase64(iv),payload:bytesToBase64(new Uint8Array(ciphertext))}
}
async function decryptBackupObject(envelope,password){
 if(!window.crypto||!crypto.subtle)throw new Error('crypto unavailable');
 if(envelope.version!==1||envelope.kdf!=='PBKDF2-SHA256'||envelope.cipher!=='AES-256-GCM'||!Number.isInteger(envelope.iterations)||envelope.iterations<100000||envelope.iterations>1000000)throw new Error('invalid backup format');
 const salt=base64ToBytes(envelope.salt),iv=base64ToBytes(envelope.iv),payload=base64ToBytes(envelope.payload);
 if(salt.length!==16||iv.length!==12||payload.length<16)throw new Error('invalid backup payload');
 const key=await deriveBackupKey(password,salt,envelope.iterations,'decrypt');
 const plain=await crypto.subtle.decrypt({name:'AES-GCM',iv},key,payload);
 return JSON.parse(new TextDecoder().decode(plain))
}
function askBackupPassword(mode){
 return new Promise(resolve=>{
  let modal=document.createElement('div');modal.id='backupPasswordModal';modal.className='modal-backdrop';
  modal.innerHTML='<div class="modal-panel"><h2>'+(mode==='export'?t('backupPassTitle'):t('backupPassTitleImport'))+'</h2><label class="field">'+t('backupPassLabel')+'</label><input id="backupPassword" type="password" maxlength="128" autocomplete="'+(mode==='export'?'new-password':'current-password')+'">'+(mode==='export'?'<label class="field">'+t('backupPassConfirm')+'</label><input id="backupPasswordConfirm" type="password" autocomplete="new-password">':'')+'<p id="backupPasswordError" class="danger"></p><div class="toolbar"><button class="primary" onclick="submitBackupPassword()">'+(mode==='export'?t('backup'):t('restoreBackup'))+'</button>'+btn('cancel','cancelBackupPassword()')+'</div></div>';
  app.appendChild(modal);window.backupPasswordResolver=resolve;window.backupPasswordMode=mode;
  document.getElementById('backupPassword').focus();
  document.getElementById('backupPassword').onkeydown=e=>{if(e.key==='Enter')submitBackupPassword()};
  const confirmInput=document.getElementById('backupPasswordConfirm');if(confirmInput)confirmInput.onkeydown=e=>{if(e.key==='Enter')submitBackupPassword()}
 })
}
function submitBackupPassword(){
 const mode=window.backupPasswordMode,password=document.getElementById('backupPassword')?.value||'',confirmPassword=document.getElementById('backupPasswordConfirm')?.value||'',error=document.getElementById('backupPasswordError');
 if(password.length<10){if(error)error.textContent=t('backupPassMin');return}
 if(mode==='export'&&password!==confirmPassword){if(error)error.textContent=t('backupPassMismatch');return}
 const resolver=window.backupPasswordResolver;window.backupPasswordResolver=null;window.backupPasswordMode=null;
 const modal=document.getElementById('backupPasswordModal');if(modal)modal.remove();if(resolver)resolver(password)
}
function cancelBackupPassword(){
 const resolver=window.backupPasswordResolver;window.backupPasswordResolver=null;window.backupPasswordMode=null;
 const modal=document.getElementById('backupPasswordModal');if(modal)modal.remove();if(resolver)resolver(null)
}
async function readBackupFile(file,requireEncrypted=false){
 if(!file||file.size>80*1024*1024)throw new Error('backup too large');
 const parsed=JSON.parse(await file.text());
 if(requireEncrypted&&(!parsed||parsed.format!=='note-encrypted-backup'))throw new Error('encrypted backup required');
 if(parsed&&parsed.format==='note-encrypted-backup'){
  const password=await askBackupPassword('import');if(!password) return null;
  return await decryptBackupObject(parsed,password)
 }
 return parsed
}
function scheduleRestoredReminders(){
 const pending=data.notes.filter(n=>!n.deleted&&n.reminder>Date.now());
 if(!pending.length||!window.NoteDevice)return;
 if(NoteDevice.notificationsEnabled&&!NoteDevice.notificationsEnabled()){window.pendingImportedReminders=pending;NoteDevice.requestNotifications()}
 else pending.forEach(n=>NoteDevice.scheduleReminder(n.id,n.title||t('untitled'),(n.body||(n.tasks||[]).map(x=>x.text).join(', ')).slice(0,120),n.reminder,n.repeat||'none'))
}
async function restoreBackupFromFile(file,recovery=false,resetPinAfterRestore=false){
 try{
  const imported=await readBackupFile(file,resetPinAfterRestore);
  if(!imported)return false;
  if(!Array.isArray(imported.notes)||!imported.notes.every(n=>n&&typeof n==='object'))throw new Error('invalid backup');
  if(!confirm(t('importWarn')))return false;
  const previousData=data;
  if(recovery&&window.NoteDevice&&NoteDevice.resetDataKey&&!NoteDevice.resetDataKey())throw new Error('data key reset failed');
  data=normalizeData(imported);if(resetPinAfterRestore)data.notes.forEach(n=>n.locked=false);storageFailure=false;storageReady=true;
  if(!(await persistDurably())){data=previousData;storageFailure=!!recovery;render();return false}
  if(window.NoteDevice){
   if(NoteDevice.cancelAllReminders)NoteDevice.cancelAllReminders();
   else previousData.notes.filter(n=>n.reminder).forEach(n=>NoteDevice.cancelReminder(n.id));
  }
  if(resetPinAfterRestore){if(!window.NoteDevice||!NoteDevice.clearPin||!NoteDevice.clearPin()){alert(t('pinRecoveryFailed'));unlocked=false;render();return false}unlocked=true;if(NoteDevice.setSecureScreen)NoteDevice.setSecureScreen(false)}
  view='home';render();scheduleRestoredReminders();tryOpenPendingReminder();return true;
 }catch(err){
  const msg=err&&err.message==='crypto unavailable'?t('cryptoUnavailable'):(err&&['invalid backup','backup too large','Invalid backup','encrypted backup required'].includes(err.message)?t('storageFileBad'):t('backupWrongPassword'));
  alert(msg);return false
 }
}

async function backup(){
 try{
  if(!window.crypto||!crypto.subtle){alert(t('cryptoUnavailable'));return}
  const password=await askBackupPassword('export');if(!password)return;
  const envelope=await encryptBackupObject(data,password),payload=JSON.stringify(envelope,null,2);
  if(window.NoteDevice&&NoteDevice.saveTextFile)NoteDevice.saveTextFile('Note-encrypted-backup.json','application/json',payload);
  else if(window.NoteDevice&&NoteDevice.share)NoteDevice.share(payload)
 }catch(err){alert(t('error'))}
}
window.autoLock=()=>{if(window.NoteDevice&&NoteDevice.hasPin&&NoteDevice.hasPin()){if(NoteDevice.setSecureScreen)NoteDevice.setSecureScreen(true);unlocked=false;view='home';render()}};
window.activityResumed=()=>{if(unlocked&&window.NoteDevice&&NoteDevice.setSecureScreen)NoteDevice.setSecureScreen(false)};
window.handleBack=()=>{if(!unlocked)return true;if(recording){stopAudio();return true}if(document.getElementById('navLayer')){closeDrawer();return true}if(document.getElementById('backupPasswordModal')){cancelBackupPassword();return true}if(document.getElementById('noteUnlockModal')){cancelNoteUnlock();return true}if(document.getElementById('drawingModal')){closeDrawing();return true}if(document.getElementById('newMenu')){closeNewMenu();return true}if(view==='image'){view='edit';render();return true}if(view==='notebookEditor'){closeNotebookEditor();return true}if(view==='subscriberEditor'){subscriberDraft=null;view='subscribers';render();return true}if(view!=='home'){view='home';render();return true}return false};
initStore();
