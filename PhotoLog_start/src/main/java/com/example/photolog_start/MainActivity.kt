/*
 * Copyright (C) 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.example.photolog_start

import android.app.AppOpsManager
import android.app.AppOpsManager.OPSTR_CAMERA
import android.app.AppOpsManager.OPSTR_COARSE_LOCATION
import android.app.AsyncNotedAppOp
import android.app.SyncNotedAppOp
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.photolog_start.ui.theme.PhotoLogTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Step 2. Register Data Access Audit Callback (as early as possible)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appOpsManager = getSystemService(AppOpsManager::class.java) as AppOpsManager
            appOpsManager.setOnOpNotedCallback(mainExecutor, DataAccessAuditListener)
        }

        setContent {
            PhotoLogTheme {
                // A surface container using the 'background' color from the theme
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val navController = rememberNavController()

                    // Users can use the app without granting all permissions up front
                    val startNavigation = Screens.Home.route

                    NavHost(navController = navController, startDestination = startNavigation) {
                        composable(Screens.Home.route) { HomeScreen(navController) }
                        composable(Screens.AddLog.route) { AddLogScreen(navController) }
                        composable(Screens.Camera.route) { CameraScreen(navController) }
                    }
                }
            }
        }
    }

    // Step 1. Create Data Access Audit Listener Object
    @RequiresApi(Build.VERSION_CODES.R)
    object DataAccessAuditListener : AppOpsManager.OnOpNotedCallback() {
        // For the purposes of this codelab, we are just logging to console,
        // but you can also integrate other logging and reporting systems here to track
        // your app's private data access.
        override fun onNoted(op: SyncNotedAppOp) {
            Log.d("DataAccessAuditListener", "Sync Private Data Accessed: ${op.op}")
        }

        override fun onSelfNoted(op: SyncNotedAppOp) {
            Log.d("DataAccessAuditListener", "Self Private Data accessed: ${op.op}")
        }

        override fun onAsyncNoted(asyncNotedAppOp: AsyncNotedAppOp) {
            val emoji = when (asyncNotedAppOp.op) {
                OPSTR_COARSE_LOCATION -> "\uD83D\uDDFA"
                OPSTR_CAMERA -> "\uD83D\uDCF8"
                else -> "?"
            }

            Log.d("DataAccessAuditListener", "Async Private Data ($emoji) Accessed: ${asyncNotedAppOp.op}")
        }
    }
}

sealed class Screens(val route: String) {
    object Home : Screens("home")
    object AddLog : Screens("add_log")
    object Camera : Screens("camera")
}