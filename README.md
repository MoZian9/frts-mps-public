# FRTS MPS — تطبيقات أندرويد

تطبيقان لشركة FRTS Media Production Services، في مشروع Gradle واحد:

| الوحدة | التطبيق | applicationId |
|---|---|---|
| `client` | تطبيق العملاء | `com.frts.mps` |
| `admin` | تطبيق الأدمن | `com.frts.mps.admin` |
| `core` | الكود المشترك: السيرفر، الشكل، النصوص، التحديث | — |

## البناء
```
SUPABASE_URL=https://<project>.supabase.co SUPABASE_ANON_KEY=<anon> ./gradlew :client:assembleRelease :admin:assembleRelease
```
المفاتيح بتتمرر وقت البناء ومش بتتحفظ في الريبو. ممنوع أي `service_role` في التطبيق.

التوقيع: `signing/frts.jks` مع `signing/signing.properties` — لازم يفضلوا في الريبو ده (خاص) عشان أي تحديث جديد يتثبت فوق القديم. لو المفتاح ضاع، أي نسخة جديدة مش هتتثبت فوق القديمة.

## القاعدة
اسم موقع التوزيع ومفيش أي حاجة تدل عليه ما تظهرش في أي مكان في التطبيقين.

## الإصدارات
كل نسخة بتطلع كـrelease في MoZian9/frts-mps-releases بملفين: frts-mps-client.apk و frts-mps-admin.apk، والتطبيقين بيقروا آخر نسخة من السيرفر.
