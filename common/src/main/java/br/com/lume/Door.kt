package br.com.lume

import android.content.Intent

/** How Lume and its agents, which live in a module of their own, talk to each other. Nothing here can be reached by another app. */
object Door {
    const val LUME = "br.com.lume"
    /** Lume's side: a provider that reads and changes what is in Lume. */
    const val AUTHORITY = "br.com.lume.door"
    private const val WORKER = "br.com.lume.agent.Worker"
    private const val SCREEN = "br.com.lume.MainActivity"

    // What Lume asks of the agents.
    const val ASK = "br.com.lume.agent.ASK"
    const val STOP = "br.com.lume.agent.STOP"
    const val ANSWER = "br.com.lume.agent.ANSWER"
    const val UNDO = "br.com.lume.agent.UNDO"
    /** One more request about a task that ended, or the answer to what it asked. */
    const val FOLLOW = "br.com.lume.agent.FOLLOW"
    const val JOB = "job"
    const val WHO = "agent"
    const val TEXT = "text"
    const val SPOKEN = "spoken"
    /** Opens Lume on the page of the agents, or on the task [JOB]. */
    const val OPEN = "agents"

    fun worker(action: String? = null) = Intent(action).setClassName(LUME, WORKER)
    fun screen(job: String? = null) = Intent().setClassName(LUME, SCREEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(OPEN, true).apply { if (job != null) putExtra(JOB, job) }
}
