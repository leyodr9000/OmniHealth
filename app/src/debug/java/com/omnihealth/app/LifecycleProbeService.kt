package com.omnihealth.app

// AVD has no pedometer. Only registration is simulated, no synthetic steps are written.
class LifecycleProbeService : StepService() {
    override fun registerStepSensor() = true
}
