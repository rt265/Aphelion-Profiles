package com.rt265.aphelionprofiles

import android.app.job.JobParameters
import android.app.job.JobService

class AutomationJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread({
            Automation.runCheck(applicationContext)
            jobFinished(params, false)
        }, "kp-job").start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}
