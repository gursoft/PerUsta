package com.perustasi.ui

import com.perustasi.core.Rules

object SettingsStore {
    fun loadRules(): Rules {
        val d = Rules()
        fun i(k: String, def: Int) = Prefs.get(k)?.toIntOrNull() ?: def
        return Rules(i("joker_penalty", d.jokerPenalty), i("open_points", d.openPoints), i("open_pairs", d.openPairs), i("pair_mult", d.pairMultiplier))
    }

    fun saveRules(r: Rules) {
        Prefs.put("joker_penalty", r.jokerPenalty.toString())
        Prefs.put("open_points", r.openPoints.toString())
        Prefs.put("open_pairs", r.openPairs.toString())
        Prefs.put("pair_mult", r.pairMultiplier.toString())
    }
}
