package io.github.dxkbroom.smoke.android

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import io.github.dxkbroom.android.StorageSnapshot
import io.github.dxkbroom.android.appStorageSnapshot
import io.github.dxkbroom.android.storageReport

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // This also exercises transitive text/measure code through the AAR.
        val fixture = storageReport("App Storage", StorageSnapshot(2048, 1536))
        check(fixture == "app-storage\nTotal: 2 KiB\nAvailable: 1.5 KiB\nUnavailable: 512 B")
        setContentView(
            TextView(this).apply {
                text =
                    "Published Android dependency OK\n\n" +
                        storageReport("Current app storage", appStorageSnapshot())
                textSize = 18f
                setPadding(32, 80, 32, 32)
            },
        )
    }
}
