package com.rt265.aphelionprofiles;

import android.app.job.JobParameters;
import android.app.job.JobService;

public class AutomationJobService extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        final JobParameters p = params;
        Thread t = new Thread(() -> {
            Automation.runCheck(getApplicationContext());
            jobFinished(p, false);
        }, "kp-job");
        t.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
