package com.rt265.aphelionprofiles

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.util.Collections

abstract class ProfileTile : TileService() {
    abstract fun idx(): Int

    override fun onStartListening() {
        VISIBLE.add(this)
        update()
    }

    override fun onStopListening() {
        VISIBLE.remove(this)
    }

    override fun onDestroy() {
        VISIBLE.remove(this)
        super.onDestroy()
    }

    override fun onClick() {
        val target = idx()
        val app = applicationContext
        showPending()
        Thread({
            try {
                Automation.migrateIfNeeded(app)
                Automation.setChoice(app, Profiles.IDS[target])
                val st = Automation.evaluate(app, true)
                Profiles.apply(app, Profiles.index(st.target), false)
            } catch (_: Throwable) {
            }
            H.post {
                updateAll()
                H.postDelayed({ updateAll() }, 900L)
            }
        }, "kp-tile").start()
    }

    private fun showPending() {
        try {
            val tile = qsTile
            if (tile != null) {
                tile.subtitle = getString(R.string.tile_applying)
                tile.updateTile()
            }
        } catch (_: Throwable) {
        }
    }

    fun update() {
        try {
            val tile = qsTile ?: return
            val s = Profiles.readStatus()
            val st = Automation.evaluate(applicationContext, false)
            val activeIdx = if (s.available) s.profileId else -1
            val choiceIdx = Profiles.index(st.choice)
            val me = idx()
            val active = activeIdx == me
            val choice = choiceIdx == me
            val sub =
                if (!s.available) {
                    getString(R.string.tile_unavailable)
                } else if (active) {
                    if (s.drift) {
                        getString(R.string.tile_drift)
                    } else if (st.rule.isNotEmpty() && !st.paused) {
                        getString(if (st.rule == "low") R.string.tile_low_battery else R.string.tile_night)
                    } else {
                        getString(R.string.tile_active)
                    }
                } else if (choice) {
                    getString(if (st.rule.isEmpty()) R.string.tile_selected else R.string.tile_your_choice)
                } else {
                    getString(R.string.tile_off)
                }
            tile.label = getString(Profiles.nameRes(me))
            tile.subtitle = sub
            tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.updateTile()
        } catch (_: Throwable) {
        }
    }

    companion object {
        val VISIBLE: MutableSet<ProfileTile> = Collections.synchronizedSet(HashSet())
        val H = Handler(Looper.getMainLooper())

        fun updateAll() {
            val tiles: Array<ProfileTile>
            synchronized(VISIBLE) {
                tiles = VISIBLE.toTypedArray()
            }
            for (tile in tiles) {
                tile.update()
            }
        }
    }
}

class BatteryTile : ProfileTile() {
    override fun idx(): Int = 0
}

class BalancedTile : ProfileTile() {
    override fun idx(): Int = 1
}

class PerformanceTile : ProfileTile() {
    override fun idx(): Int = 2
}

class GamingTile : ProfileTile() {
    override fun idx(): Int = 3
}
