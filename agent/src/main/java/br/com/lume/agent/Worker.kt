package br.com.lume.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import br.com.lume.Door

/** Does the jobs, one at a time, with the screen closed. It is also where Lume's requests arrive. */
class Worker : Service() {
    private var last = 0
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        Office.open(this)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("agents", "Lume Agents trabalhando", NotificationManager.IMPORTANCE_LOW))
        startForeground(814, Notification.Builder(this, "agents").setSmallIcon(R.drawable.ic_agent).setContentTitle("Um Lume Agent está trabalhando")
            .setContentIntent(PendingIntent.getActivity(this, 0, Door.screen(), PendingIntent.FLAG_IMMUTABLE)).setOngoing(true).build())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        last = startId
        val job = intent?.getStringExtra(Door.JOB).orEmpty()
        val text = intent?.getStringExtra(Door.TEXT).orEmpty()
        when (intent?.action) {
            Door.ASK -> if (text.isNotBlank()) Office.ask(agents.firstOrNull { it.id == intent.getStringExtra(Door.WHO) }, text, intent.getBooleanExtra(Door.SPOKEN, false))
            Door.STOP -> (if (job.isEmpty()) Office.current()?.id else job)?.let(Office::stop)
            Door.ANSWER -> Office.answer(job, text)
            Door.FOLLOW -> Office.tell(job, text, spoken = true)
            Door.UNDO -> Thread { Office.undo(job) }.start()
        }
        work()
        return START_STICKY
    }

    private fun work() {
        if (Office.working) return
        Office.working = true
        Thread({
            while (true) {
                val job = Office.pending() ?: break
                // Whatever goes wrong with a task, Lume goes on. After a few tries the engine gives the task up.
                try { Office.work(job.id) } catch (_: Exception) { Thread.sleep(500) }
            }
            android.os.Handler(mainLooper).post {
                Office.working = false
                // A request that arrived in the last moment keeps the service.
                if (Office.pending() != null) work() else { stopSelf(last); Office.leaveSoon() }
            }
        }, "agent-work").start()
    }
}
