package com.mhb.planner
import android.app.*
import android.appwidget.*
import android.content.*
import android.os.Bundle
import android.webkit.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

data class Task(var id:String,var title:String,var date:String,var time:String,var period:String,var priority:String,var done:Boolean)

object TaskStore{
    const val FILE="shared_tasks.json"
    fun file(c:Context)=File(c.filesDir,FILE)
    fun load(c:Context):MutableList<Task>{
        val f=file(c);val l=mutableListOf<Task>()
        if(!f.exists())return l
        try{
            val a=JSONArray(f.readText())
            for(i in 0 until a.length()){
                val o=a.getJSONObject(i)
                l.add(Task(o.optString("id"),o.optString("title"),o.optString("date"),o.optString("time"),o.optString("period","daily"),o.optString("priority","normal"),o.optBoolean("done",false)))
            }
        }catch(e:Exception){}
        return l
    }
    fun save(c:Context,l:List<Task>){
        val a=JSONArray()
        l.forEach{
            val o=JSONObject()
            o.put("id",it.id);o.put("title",it.title);o.put("date",it.date);o.put("time",it.time);o.put("period",it.period);o.put("priority",it.priority);o.put("done",it.done)
            a.put(o)
        }
        file(c).writeText(a.toString())
        TasksWidgetProvider.refreshAll(c)
    }
}

class MainActivity:AppCompatActivity(){
    lateinit var web:WebView
    override fun onCreate(b:Bundle?){
        super.onCreate(b)
        web=WebView(this);setContentView(web)
        web.settings.javaScriptEnabled=true
        web.settings.domStorageEnabled=true
        web.addJavascriptInterface(Bridge(),"AndroidBridge")
        web.loadDataWithBaseURL(null,HTML,"text/html","UTF-8",null)
    }
    inner class Bridge{
        @JavascriptInterface fun getTasks():String=TaskStore.file(this@MainActivity).takeIf{it.exists()}?.readText()?:"[]"
        @JavascriptInterface fun saveTasks(j:String){
            val a=JSONArray(j);val l=mutableListOf<Task>()
            for(i in 0 until a.length()){
                val o=a.getJSONObject(i)
                l.add(Task(o.optString("id"),o.optString("title"),o.optString("date"),o.optString("time"),o.optString("period","daily"),o.optString("priority","normal"),o.optBoolean("done",false)))
            }
            TaskStore.save(this@MainActivity,l)
            ReminderScheduler.rescheduleAll(this@MainActivity,l)
        }
    }
}

class QuickAddActivity:AppCompatActivity(){
    override fun onCreate(b:Bundle?){
        super.onCreate(b)
        val root=LinearLayout(this);root.orientation=LinearLayout.VERTICAL;root.setPadding(40,40,40,40)
        val t=EditText(this);t.hint="title"
        val d=EditText(this);d.hint="YYYY-MM-DD"
        val tm=EditText(this);tm.hint="HH:mm"
        val btn=Button(this);btn.text="save"
        root.addView(t);root.addView(d);root.addView(tm);root.addView(btn)
        setContentView(root)
        val c=Calendar.getInstance()
        d.setText(SimpleDateFormat("yyyy-MM-dd",Locale.US).format(c.time))
        tm.setText(SimpleDateFormat("HH:mm",Locale.US).format(c.time))
        btn.setOnClickListener{
            val tt=t.text.toString().trim();if(tt.isEmpty())return@setOnClickListener
            val l=TaskStore.load(this).toMutableList()
            val task=Task(System.currentTimeMillis().toString(),tt,d.text.toString(),tm.text.toString(),"daily","normal",false)
            l.add(task);TaskStore.save(this,l);ReminderScheduler.schedule(this,task);finish()
        }
    }
}

class TasksWidgetProvider:AppWidgetProvider(){
    override fun onUpdate(c:Context,m:AppWidgetManager,i:IntArray){i.forEach{upd(c,m,it)}}
    companion object{
        fun refreshAll(c:Context){
            val m=AppWidgetManager.getInstance(c)
            val ids=m.getAppWidgetIds(ComponentName(c,TasksWidgetProvider::class.java))
            ids.forEach{upd(c,m,it)}
        }
        private fun upd(c:Context,m:AppWidgetManager,id:Int){
            val v=RemoteViews(c.packageName,R.layout.widget_layout)
            val today=SimpleDateFormat("yyyy-MM-dd",Locale.US).format(Date())
            val ts=TaskStore.load(c)
            val tl=ts.filter{!it.done&&it.date==today}
            val ov=ts.filter{!it.done&&it.date<today}
            val sb=StringBuilder()
            if(ov.isNotEmpty()){sb.append("Overdue: "+ov.size+"\n");ov.take(2).forEach{sb.append("- "+it.title+"\n")}}
            if(tl.isEmpty()&&ov.isEmpty())sb.append("No tasks today") else tl.take(4).forEach{sb.append("- "+it.title+" "+it.time+"\n")}
            v.setTextViewText(R.id.tvTasks,sb.toString().trim())
            v.setTextViewText(R.id.tvDate,"Today: "+today)
            val pi=PendingIntent.getActivity(c,0,Intent(c,QuickAddActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            v.setOnClickPendingIntent(R.id.btnAdd,pi)
            m.updateAppWidget(id,v)
        }
    }
}

object ReminderScheduler{
    fun schedule(c:Context,t:Task){
        if(t.done)return
        val cal=Calendar.getInstance()
        try{val y=t.date.split("-");val h=t.time.split(":");cal.set(y[0].toInt(),y[1].toInt()-1,y[2].toInt(),h[0].toInt(),h[1].toInt(),0)}catch(e:Exception){return}
        if(cal.timeInMillis<System.currentTimeMillis())return
        val am=c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val i=Intent(c,ReminderReceiver::class.java).apply{putExtra("title",t.title);putExtra("id",t.id)}
        val pi=PendingIntent.getBroadcast(c,t.id.hashCode(),i,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try{am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,cal.timeInMillis,pi)}catch(e:SecurityException){am.set(AlarmManager.RTC_WAKEUP,cal.timeInMillis,pi)}
    }
    fun rescheduleAll(c:Context,l:List<Task>){l.forEach{schedule(c,it)}}
}

class ReminderReceiver:BroadcastReceiver(){
    override fun onReceive(c:Context,i:Intent){
        val t=i.getStringExtra("title")?:return
        val nm=c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("planner","Reminder",NotificationManager.IMPORTANCE_HIGH))
        val n=Notification.Builder(c,"planner").setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("Planner").setContentText(t).setAutoCancel(true).build()
        nm.notify(i.getIntExtra("id",0).hashCode(),n)
    }
}

class BootReceiver:BroadcastReceiver(){
    override fun onReceive(c:Context,i:Intent){
        if(i.action==Intent.ACTION_BOOT_COMPLETED)ReminderScheduler.rescheduleAll(c,TaskStore.load(c))
    }
}

val HTML = """
<!DOCTYPE html><html lang="fa" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>برنامه‌ریز من</title><style>
*{box-sizing:border-box}body{margin:0;font-family:system-ui,Tahoma,sans-serif;background:#eef4f2}
header{background:#0F6B57;color:#fff;padding:14px;font-size:18px;font-weight:600}
main{padding:12px;padding-bottom:90px}
.sec{background:#fff;border-radius:14px;padding:12px;margin-bottom:12px}
.sec h2{margin:0 0 8px;font-size:15px;color:#0F6B57}
.t{display:flex;align-items:center;gap:8px;padding:10px 6px;border-bottom:1px solid #f0f0f0}
.t:last-child{border-bottom:none}.t.urgent{background:#ffebee}.t.done .ti{text-decoration:line-through;color:#999}
.t .ti{flex:1;font-size:14px}.t .m{font-size:11px;color:#777}
.t .c{width:26px;height:26px;border-radius:50%;border:2px solid #0F6B57;text-align:center;line-height:22px}
.t.done .c{background:#0F6B57;color:#fff}
.fab{position:fixed;bottom:20px;left:50%;transform:translateX(-50%);background:#0F6B57;color:#fff;border:none;border-radius:28px;padding:14px 28px;font-size:15px;font-weight:600}
.modal{position:fixed;inset:0;background:rgba(0,0,0,.55);display:none;align-items:center;justify-content:center}
.modal.show{display:flex}.card{background:#fff;border-radius:16px;padding:16px;width:90%;max-width:400px}
.card input,.card select{width:100%;padding:10px;margin:6px 0;border:1px solid #ddd;border-radius:10px;font-size:14px}
.actions{display:flex;gap:8px;margin-top:10px}.actions button{flex:1;padding:12px;border:none;border-radius:10px;font-size:14px;font-weight:600}
.p{background:#0F6B57;color:#fff}.x{background:#eee}
</style></head><body><header>برنامه‌ریز من</header><main>
<div class="sec"><h2>امروز</h2><div id="lT"></div></div>
<div class="sec"><h2>عقب‌افتاده</h2><div id="lO"></div></div>
<div class="sec"><h2>آینده</h2><div id="lF"></div></div>
</main><button class="fab" onclick="openM()">+ کار جدید</button>
<div class="modal" id="m"><div class="card">
<input id="ti" placeholder="عنوان کار"><input id="da" type="date"><input id="tm" type="time">
<select id="ca"><option value="daily">روزانه</option><option value="soon">به‌زودی</option><option value="longterm">بلندمدت</option></select>
<div class="actions"><button class="x" onclick="closeM()">انصراف</button><button class="p" onclick="saveT()">ذخیره</button></div>
</div></div><script>
var tasks=[];var br=(typeof AndroidBridge!=="undefined")?AndroidBridge:null;
function load(){if(br){try{tasks=JSON.parse(br.getTasks()||"[]");return}catch(e){}}try{tasks=JSON.parse(localStorage.getItem("barname_riz_man_v1")||"[]")}catch(e){tasks=[]}}
function save(){var s=JSON.stringify(tasks);if(br){br.saveTasks(s)}else{localStorage.setItem("barname_riz_man_v1",s)}}
function td(){var d=new Date();return d.getFullYear()+"-"+String(d.getMonth()+1).padStart(2,"0")+"-"+String(d.getDate()).padStart(2,"0")}
function fill(id,a){var e=document.getElementById(id);if(!a.length){e.innerHTML="<div style='color:#999;padding:8px;text-align:center;font-size:13px'>خالی</div>";return}
e.innerHTML=a.map(function(t){return "<div class='t "+(t.done?"done":"")+"'><div class='c' onclick='tg(\'"+t.id+"\')'>"+(t.done?"✓":"")+"</div><div class='ti'>"+t.title+"<div class='m'>"+t.date+" "+t.time+"</div></div></div>"}).join("")}
function render(){var t=td();fill("lT",tasks.filter(function(x){return x.date===t&&!x.done}));fill("lO",tasks.filter(function(x){return x.date<t&&!x.done}));fill("lF",tasks.filter(function(x){return x.date>t&&!x.done}))}
function openM(){document.getElementById("m").classList.add("show");document.getElementById("ti").value="";document.getElementById("da").value=td();var d=new Date();document.getElementById("tm").value=String(d.getHours()).padStart(2,"0")+":"+String(d.getMinutes()).padStart(2,"0")}
function closeM(){document.getElementById("m").classList.remove("show")}
function saveT(){var t=document.getElementById("ti").value.trim();if(!t){alert("عنوان");return}tasks.push({id:String(Date.now()),title:t,date:document.getElementById("da").value,time:document.getElementById("tm").value,period:document.getElementById("ca").value,priority:"normal",done:false});save();closeM();render()}
function tg(id){var t=tasks.find(function(x){return x.id===id});if(t){t.done=!t.done;save();render()}}
load();render();
</script></body></html>
"""
