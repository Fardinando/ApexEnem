package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.ui.theme.ApexColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(onEnter: () -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    var senha by rememberSaveable { mutableStateOf("") }

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(ApexColors.Dark, ApexColors.Slate900, ApexColors.Dark)
                )
            )
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp)
                .padding(top = 80.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(listOf(ApexColors.Blue600, ApexColors.Purple600))),
                contentAlignment = Alignment.Center,
            ) {
                Text("A", color = androidx.compose.ui.graphics.Color.White, fontSize = 40.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "Suba sua nota no ENEM estudando só o que você erra",
                color = ApexColors.Slate100,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                lineHeight = 28.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "10 IAs corrigindo redação. Simulados com TRI oficial. Grátis.",
                color = ApexColors.Slate400,
                textAlign = TextAlign.Center,
                fontSize = 13.sp,
            )

            Spacer(Modifier.height(48.dp))
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("E-mail") },
                leadingIcon = { Icon(Icons.Outlined.Email, null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedTextColor = ApexColors.Slate100,
                    focusedTextColor = ApexColors.Slate100,
                ),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = senha,
                onValueChange = { senha = it },
                label = { Text("Senha") },
                leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedTextColor = ApexColors.Slate100,
                    focusedTextColor = ApexColors.Slate100,
                ),
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onEnter,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Entrar", fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Outlined.ArrowForward, null)
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onEnter, modifier = Modifier.fillMaxWidth()) {
                Text("Criar conta grátis", color = ApexColors.Blue400)
            }
            Spacer(Modifier.weight(1f))
            Text(
                "Sem cartão. Sem período de teste. Grátis de verdade.",
                color = ApexColors.Slate500,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}
