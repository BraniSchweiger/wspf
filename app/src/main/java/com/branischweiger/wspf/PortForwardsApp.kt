package com.branischweiger.wspf

import android.app.Application

class PortForwardsApp : Application() {

    val ruleStore: RuleStore by lazy { RuleStore(this) }
}