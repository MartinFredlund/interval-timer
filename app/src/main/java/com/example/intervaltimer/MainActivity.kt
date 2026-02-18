package com.example.intervaltimer

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.intervaltimer.ui.theme.IntervalTimerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            IntervalTimerTheme {
                IntervalTimerScreen()
            }
        }
    }
}

@Composable
fun IntervalTimerScreen() {
    var workTimeInSeconds by remember { mutableIntStateOf(10 * 60) }
    var restTimeInSeconds by remember { mutableIntStateOf(3 * 60) }
    var intervalCount by remember { mutableIntStateOf(3) }
    var isTimerRunning by remember { mutableStateOf(false) }
    var showCongratsScreen by remember { mutableStateOf(false) }
    
    val context = LocalContext.current
    
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            isTimerRunning = true
        }
    }
    
    fun checkPermissionAndStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            
            if (hasPermission) {
                isTimerRunning = true
            } else {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            isTimerRunning = true
        }
    }

    // Animated screen transitions
    AnimatedContent(
        targetState = if (showCongratsScreen) "congrats" else if (isTimerRunning) "timer" else "main",
        transitionSpec = {
            fadeIn(animationSpec = tween(300)) + scaleIn(
                initialScale = 0.95f,
                animationSpec = tween(300)
            ) togetherWith fadeOut(animationSpec = tween(300)) + scaleOut(
                targetScale = 0.95f,
                animationSpec = tween(300)
            )
        },
        label = "screen_transition"
    ) { targetScreen ->
        when (targetScreen) {
            "congrats" -> CongratsScreen(
                onBackToHome = {
                    showCongratsScreen = false
                    isTimerRunning = false
                }
            )
            "timer" -> TimerScreen(
            workTimeInSeconds = workTimeInSeconds,
            restTimeInSeconds = restTimeInSeconds,
            totalRounds = intervalCount,
            context = context,
            onFinish = {
                isTimerRunning = false
                showCongratsScreen = true
            },
            onAbort = {
                isTimerRunning = false
            }
            )
            "main" -> MainConfigScreen(
                workTimeInSeconds = workTimeInSeconds,
                restTimeInSeconds = restTimeInSeconds,
                intervalCount = intervalCount,
                onWorkTimeChange = { workTimeInSeconds = it },
                onRestTimeChange = { restTimeInSeconds = it },
                onIntervalCountChange = { intervalCount = it },
                onStartClick = { checkPermissionAndStart() }
            )
        }
    }
}

@Composable
fun MainConfigScreen(
    workTimeInSeconds: Int,
    restTimeInSeconds: Int,
    intervalCount: Int,
    onWorkTimeChange: (Int) -> Unit,
    onRestTimeChange: (Int) -> Unit,
    onIntervalCountChange: (Int) -> Unit,
    onStartClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(32.dp))
            
            Text(
                text = "Interval Timer",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            // Total workout time preview
            val totalWorkoutTime = (workTimeInSeconds * intervalCount) + (restTimeInSeconds * (intervalCount - 1))
            val totalMinutes = totalWorkoutTime / 60
            val totalSeconds = totalWorkoutTime % 60
            Text(
                text = "Total: ${totalMinutes}m ${if (totalSeconds > 0) "${totalSeconds}s" else ""}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium
            )
            
            Spacer(modifier = Modifier.height(24.dp))

            TimeCard(
                label = "Work",
                timeInSeconds = workTimeInSeconds,
                onTimeChange = onWorkTimeChange,
                isPrimary = true
            )

            TimeCard(
                label = "Rest",
                timeInSeconds = restTimeInSeconds,
                onTimeChange = onRestTimeChange,
                isPrimary = false
            )

            IntervalCounter(
                count = intervalCount,
                onCountChange = onIntervalCountChange
            )

            Spacer(modifier = Modifier.weight(1f))

            var isPressed by remember { mutableStateOf(false) }
            val scale by animateFloatAsState(
                targetValue = if (isPressed) 0.95f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "button_scale"
            )
            
            Button(
                onClick = { 
                    onStartClick()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                isPressed = true
                                tryAwaitRelease()
                                isPressed = false
                            }
                        )
                    },
                shape = RoundedCornerShape(32.dp)
            ) {
                Text(
                    text = "Start",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
fun IntervalCounter(
    count: Int,
    onCountChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Rounds",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            IconButton(
                onClick = { if (count > 1) onCountChange(count - 1) },
                modifier = Modifier.size(44.dp)
            ) {
                Text(
                    text = "−",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Light,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                )
            }
            Text(
                text = "$count",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onBackground
            )
            IconButton(
                onClick = { onCountChange(count + 1) },
                modifier = Modifier.size(44.dp)
            ) {
                Text(
                    text = "+",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Light,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TimeCard(
    label: String,
    timeInSeconds: Int,
    onTimeChange: (Int) -> Unit,
    isPrimary: Boolean
) {
    val minutes = timeInSeconds / 60
    val seconds = timeInSeconds % 60
    val formattedTime = String.format("%02d:%02d", minutes, seconds)
    
    var isDecreaseHolding by remember { mutableStateOf(false) }
    var isIncreaseHolding by remember { mutableStateOf(false) }
    var showDialog by remember { mutableStateOf(false) }
    var minuteInput by remember { mutableStateOf(TextFieldValue("")) }
    var secondInput by remember { mutableStateOf(TextFieldValue("")) }
    val minuteFocusRequester = remember { FocusRequester() }
    
    val currentTime by rememberUpdatedState(timeInSeconds)
    val currentOnTimeChange by rememberUpdatedState(onTimeChange)
    
    // Handle continuous decrease
    LaunchedEffect(isDecreaseHolding) {
        if (isDecreaseHolding) {
            while (isDecreaseHolding) {
                delay(200)
                if (isDecreaseHolding && currentTime >= 60) {
                    currentOnTimeChange(currentTime - 60)
                }
            }
        }
    }
    
    // Handle continuous increase
    LaunchedEffect(isIncreaseHolding) {
        if (isIncreaseHolding) {
            while (isIncreaseHolding && currentTime < 3600) {
                delay(200)
                if (isIncreaseHolding && currentTime < 3600) {
                    currentOnTimeChange(minOf(currentTime + 60, 3600))
                }
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isPrimary) 
                MaterialTheme.colorScheme.primaryContainer 
            else 
                MaterialTheme.colorScheme.secondaryContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Normal,
                color = if (isPrimary)
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                else
                    MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = formattedTime,
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Normal,
                color = if (isPrimary)
                    MaterialTheme.colorScheme.onPrimaryContainer
                else
                    MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.clickable {
                    val minText = minutes.toString()
                    val secText = seconds.toString()
                    minuteInput = TextFieldValue(
                        text = minText,
                        selection = TextRange(0, minText.length)
                    )
                    secondInput = TextFieldValue(
                        text = secText,
                        selection = TextRange(0, secText.length)
                    )
                    showDialog = true
                }
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    val time = currentTime
                                    if (time >= 15) currentOnTimeChange(time - 15)
                                },
                                onLongPress = {
                                    val time = currentTime
                                    if (time >= 60) {
                                        currentOnTimeChange(time - 60)
                                        isDecreaseHolding = true
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.any { !it.pressed }) {
                                        isDecreaseHolding = false
                                        break
                                    }
                                }
                            }
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Text("−", fontWeight = FontWeight.Normal, fontSize = 28.sp)
                    }
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    val time = currentTime
                                    if (time < 3600) currentOnTimeChange(minOf(time + 15, 3600))
                                },
                                onLongPress = {
                                    val time = currentTime
                                    if (time < 3600) {
                                        currentOnTimeChange(minOf(time + 60, 3600))
                                        isIncreaseHolding = true
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.any { !it.pressed }) {
                                        isIncreaseHolding = false
                                        break
                                    }
                                }
                            }
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Text("+", fontWeight = FontWeight.Normal, fontSize = 28.sp)
                    }
                }
            }
        }
    }
    
    if (showDialog) {
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(100)
            minuteFocusRequester.requestFocus()
        }
        
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Enter time", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 24.dp)
                    ) {
                        // Minutes field
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            OutlinedTextField(
                                value = minuteInput,
                                onValueChange = { newValue ->
                                    if (newValue.text.isEmpty() || (newValue.text.all { it.isDigit() } && newValue.text.toIntOrNull()?.let { it <= 60 } == true)) {
                                        minuteInput = newValue
                                    }
                                },
                                textStyle = MaterialTheme.typography.displaySmall.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                                singleLine = true,
                                modifier = Modifier
                                    .size(120.dp, 80.dp)
                                    .focusRequester(minuteFocusRequester)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Min", style = MaterialTheme.typography.bodyLarge)
                        }
                        
                        Text(
                            ":",
                            style = MaterialTheme.typography.displayMedium,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        
                        // Seconds field
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            OutlinedTextField(
                                value = secondInput,
                                onValueChange = { newValue ->
                                    if (newValue.text.isEmpty() || (newValue.text.all { it.isDigit() } && newValue.text.toIntOrNull()?.let { it < 60 } == true)) {
                                        secondInput = newValue
                                    }
                                },
                                textStyle = MaterialTheme.typography.displaySmall.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                                singleLine = true,
                                modifier = Modifier.size(120.dp, 80.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("S", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val mins = minuteInput.text.toIntOrNull() ?: 0
                        val secs = secondInput.text.toIntOrNull() ?: 0
                        if (mins in 0..60 && secs in 0..59) {
                            val totalSeconds = (mins * 60 + secs).coerceIn(0, 3600)
                            onTimeChange(totalSeconds)
                            showDialog = false
                        }
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun CongratsScreen(
    onBackToHome: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "🎉",
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 120.sp)
            )
            
            Spacer(modifier = Modifier.height(24.dp))
            
            Text(
                text = "Congratulations!",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = "You completed all rounds!",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
            )
            
            Spacer(modifier = Modifier.height(48.dp))
            
            Button(
                onClick = onBackToHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(28.dp)
            ) {
                Text(
                    text = "Back to Home",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun TimerScreen(
    workTimeInSeconds: Int,
    restTimeInSeconds: Int,
    totalRounds: Int,
    context: Context,
    onFinish: () -> Unit,
    onAbort: () -> Unit
) {
    var currentRound by remember { mutableIntStateOf(1) }
    var isWorkPhase by remember { mutableStateOf(true) }
    var timeRemaining by remember { mutableIntStateOf(3) }
    var totalTimeInPhase by remember { mutableIntStateOf(3) }
    var timerService by remember { mutableStateOf<TimerService?>(null) }
    var isPaused by remember { mutableStateOf(false) }
    var isCountdown by remember { mutableStateOf(true) }
    
    val serviceConnection = remember {
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                try {
                    val binder = service as? TimerService.TimerBinder ?: return
                    timerService = binder.getService()
                    timerService?.startTimer(
                        workTime = workTimeInSeconds,
                        restTime = restTimeInSeconds,
                        rounds = totalRounds,
                        onUpdate = { time, round, isWork ->
                            timeRemaining = time
                            currentRound = round
                            isWorkPhase = isWork
                            isCountdown = timerService?.isCountdown ?: false
                            totalTimeInPhase = if (timerService?.isCountdown == true) {
                                3
                            } else if (isWork) {
                                workTimeInSeconds
                            } else {
                                restTimeInSeconds
                            }
                        },
                        onFinish = {
                            try {
                                onFinish()
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    )
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            
            override fun onServiceDisconnected(name: ComponentName?) {
                timerService = null
            }
        }
    }
    
    LaunchedEffect(Unit) {
        var isBound = false
        try {
            val intent = Intent(context, TimerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            // Small delay to ensure service is ready
            kotlinx.coroutines.delay(200)
            isBound = context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    DisposableEffect(Unit) {
        onDispose {
            try {
                context.unbindService(serviceConnection)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Animated background color for phase changes
    val backgroundColor by animateColorAsState(
        targetValue = when {
            isCountdown -> MaterialTheme.colorScheme.background
            isWorkPhase -> MaterialTheme.colorScheme.background.copy(alpha = 1f)
            else -> MaterialTheme.colorScheme.background
        },
        animationSpec = tween(durationMillis = 500),
        label = "background_color"
    )
    
    val overlayColor by animateColorAsState(
        targetValue = when {
            isCountdown -> Color(0xFFFF9800).copy(alpha = 0.05f)
            isWorkPhase -> Color(0xFF6750A4).copy(alpha = 0.05f)
            else -> Color(0xFF4CAF50).copy(alpha = 0.05f)
        },
        animationSpec = tween(durationMillis = 500),
        label = "overlay_color"
    )
    
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = backgroundColor
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(overlayColor),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top status area
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 40.dp)
                ) {
                    Text(
                        text = if (isCountdown) "Get Ready!" else if (isWorkPhase) "Work" else "Rest",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                    
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Text(
                        text = "Round $currentRound of $totalRounds",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f)
                    )
                }
                
                // Circular timer
                Box(
                    contentAlignment = Alignment.Center
                ) {
                    // Smooth animated progress
                    val targetProgress = timeRemaining.toFloat() / totalTimeInPhase.toFloat()
                    val progress by animateFloatAsState(
                        targetValue = targetProgress,
                        animationSpec = tween(durationMillis = 300, easing = LinearEasing),
                        label = "progress_animation"
                    )
                    
                    Canvas(modifier = Modifier.size(320.dp)) {
                        val strokeWidth = 6.dp.toPx()
                        
                        // Background circle
                        drawCircle(
                            color = Color.Gray.copy(alpha = 0.15f),
                            radius = size.minDimension / 2 - strokeWidth / 2,
                            style = Stroke(width = strokeWidth)
                        )
                        
                        // Progress circle
                        drawArc(
                            color = if (isCountdown)
                                Color(0xFFFF9800) // Orange for countdown
                            else if (isWorkPhase) 
                                Color(0xFF6750A4) 
                            else 
                                Color(0xFF4CAF50),
                            startAngle = -90f,
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                            size = Size(
                                size.minDimension - strokeWidth,
                                size.minDimension - strokeWidth
                            ),
                            topLeft = Offset(strokeWidth / 2, strokeWidth / 2)
                        )
                    }
                    
                    Text(
                        text = if (isCountdown) {
                            if (timeRemaining == 0) "" else "$timeRemaining"
                        } else {
                            formatTime(timeRemaining)
                        },
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 72.sp
                        ),
                        fontWeight = FontWeight.Light,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                
                // Bottom button area
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    var isPausePressed by remember { mutableStateOf(false) }
                    val pauseScale by animateFloatAsState(
                        targetValue = if (isPausePressed) 0.95f else 1f,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        label = "pause_button_scale"
                    )
                    
                    FilledTonalButton(
                        onClick = {
                            if (isPaused) {
                                timerService?.resumeTimer()
                                isPaused = false
                            } else {
                                timerService?.pauseTimer()
                                isPaused = true
                            }
                        },
                        enabled = !isCountdown,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .graphicsLayer {
                                scaleX = pauseScale
                                scaleY = pauseScale
                            }
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        if (!isCountdown) {
                                            isPausePressed = true
                                            tryAwaitRelease()
                                            isPausePressed = false
                                        }
                                    }
                                )
                            },
                        shape = RoundedCornerShape(28.dp)
                    ) {
                        Text(
                            text = if (isPaused) "Resume" else "Pause",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    
                    var isAbortPressed by remember { mutableStateOf(false) }
                    val abortScale by animateFloatAsState(
                        targetValue = if (isAbortPressed) 0.95f else 1f,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        label = "abort_button_scale"
                    )
                    
                    FilledTonalButton(
                        onClick = {
                            timerService?.stopTimer()
                            onAbort()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .graphicsLayer {
                                scaleX = abortScale
                                scaleY = abortScale
                            }
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        isAbortPressed = true
                                        tryAwaitRelease()
                                        isAbortPressed = false
                                    }
                                )
                            },
                        shape = RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) {
                        Text(
                            text = "Abort",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

fun formatTime(seconds: Int): String {
    val minutes = seconds / 60
    val secs = seconds % 60
    return String.format("%02d:%02d", minutes, secs)
}

@Preview(showBackground = true)
@Composable
fun IntervalTimerScreenPreview() {
    IntervalTimerTheme {
        IntervalTimerScreen()
    }
}