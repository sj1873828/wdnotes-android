package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.ui.screens.NoteEditorScreen
import com.example.ui.screens.NotesListScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.WdNotesTheme
import com.example.ui.viewmodel.NotesViewModel

enum class AppScreen {
    LIST,
    EDITOR,
    SETTINGS
}

class MainActivity : ComponentActivity() {

    private val viewModel: NotesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.util.AppLogger.init(applicationContext, viewModel.preferencesManager)
        com.example.util.AppLogger.i("MainActivity", "Aplicación iniciada")
        enableEdgeToEdge()

        setContent {
            val isDarkTheme by viewModel.preferencesManager.isDarkThemeFlow.collectAsState()
            var currentScreen by remember { mutableStateOf(AppScreen.LIST) }
            var activeNote by remember { mutableStateOf<com.example.model.Note?>(null) }

            WdNotesTheme(darkTheme = isDarkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = currentScreen,
                        transitionSpec = {
                            val animSpec = tween<Float>(durationMillis = 300, easing = FastOutSlowInEasing)
                            val intOffsetSpec = tween<androidx.compose.ui.unit.IntOffset>(durationMillis = 300, easing = FastOutSlowInEasing)

                            if (initialState == AppScreen.EDITOR && targetState == AppScreen.LIST) {
                                // Going back from Editor to List: EXACT INVERSE of opening editor
                                // The edited note slides from left to right (0 to +it)
                                // The list slides in from the left (-it to 0)
                                // Editor stays on top during slide out so it visibly slides across and off the screen
                                slideInHorizontally(animationSpec = intOffsetSpec, initialOffsetX = { -it })
                                    .togetherWith(slideOutHorizontally(animationSpec = intOffsetSpec, targetOffsetX = { it }))
                                    .apply { targetContentZIndex = -1f }
                            } else if (initialState == AppScreen.LIST && targetState == AppScreen.EDITOR) {
                                // Opening Editor from List:
                                // Editor slides in from right to left (+it to 0)
                                // List slides out to the left (0 to -it)
                                // Editor enters on top
                                slideInHorizontally(animationSpec = intOffsetSpec, initialOffsetX = { it })
                                    .togetherWith(slideOutHorizontally(animationSpec = intOffsetSpec, targetOffsetX = { -it }))
                                    .apply { targetContentZIndex = 1f }
                            } else if (initialState == AppScreen.SETTINGS && targetState == AppScreen.LIST) {
                                // Back from Settings to List
                                slideInHorizontally(animationSpec = intOffsetSpec, initialOffsetX = { -it })
                                    .togetherWith(slideOutHorizontally(animationSpec = intOffsetSpec, targetOffsetX = { it }))
                                    .apply { targetContentZIndex = -1f }
                            } else if (initialState == AppScreen.LIST && targetState == AppScreen.SETTINGS) {
                                // Open Settings from List
                                slideInHorizontally(animationSpec = intOffsetSpec, initialOffsetX = { it })
                                    .togetherWith(slideOutHorizontally(animationSpec = intOffsetSpec, targetOffsetX = { -it }))
                                    .apply { targetContentZIndex = 1f }
                            } else {
                                (fadeIn(animationSpec = animSpec)).togetherWith(fadeOut(animationSpec = animSpec))
                            }
                        },
                        label = "screen_transition"
                    ) { screen ->
                        when (screen) {
                            AppScreen.LIST -> {
                                NotesListScreen(
                                    viewModel = viewModel,
                                    onOpenNote = { note ->
                                        viewModel.selectNoteForEditing(note)
                                        activeNote = note
                                        currentScreen = AppScreen.EDITOR
                                    },
                                    onOpenSettings = {
                                        currentScreen = AppScreen.SETTINGS
                                    }
                                )
                            }

                            AppScreen.EDITOR -> {
                                val currentNote = activeNote
                                if (currentNote != null) {
                                    NoteEditorScreen(
                                        note = currentNote,
                                        viewModel = viewModel,
                                        onBack = {
                                            viewModel.clearEditingNote()
                                            currentScreen = AppScreen.LIST
                                        },
                                        onNavigateToNote = { targetNote ->
                                            viewModel.selectNoteForEditing(targetNote)
                                            activeNote = targetNote
                                        }
                                    )
                                } else {
                                    currentScreen = AppScreen.LIST
                                }
                            }

                            AppScreen.SETTINGS -> {
                                SettingsScreen(
                                    viewModel = viewModel,
                                    onBack = {
                                        currentScreen = AppScreen.LIST
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
