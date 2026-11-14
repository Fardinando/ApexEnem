package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.ui.theme.ApexColors

@Composable
fun PerfilScreen(onLogout: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(ApexColors.Blue600, ApexColors.Purple600))),
            contentAlignment = Alignment.Center,
        ) {
            Text("F", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.height(10.dp))
        Text("Fernando Anderson", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text("Nível 3 · 820 XP · Streak 7 dias", color = ApexColors.Slate500, fontSize = 12.sp)
        Spacer(Modifier.height(20.dp))

        Section("Meus dados (LGPD Art. 18)") {
            Row(Icons.Outlined.Download, "Baixar meus dados") {}
            Row(Icons.Outlined.DriveFileRenameOutline, "Editar perfil") {}
            Row(Icons.Outlined.Shield, "Ativar 2FA (TOTP)") {}
        }
        Section("Plano e moedas") {
            Row(Icons.Outlined.MonetizationOn, "Moedas: 12 · reset semanal: 15") {}
            Row(Icons.Outlined.Workspaces, "Plano: Grátis") {}
            Row(Icons.Outlined.PlayCircle, "Ver anúncio e ganhar 5 moedas") {}
        }
        Section("Suporte") {
            Row(Icons.Outlined.MailOutline, "Falar com o DPO") {}
            Row(Icons.Outlined.Flag, "Denunciar conteúdo") {}
            Row(Icons.Outlined.Policy, "Termos e Privacidade") {}
        }

        Spacer(Modifier.height(20.dp))
        OutlinedButton(
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Outlined.Logout, null)
            Spacer(Modifier.width(6.dp))
            Text("Sair")
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "Mockup v0.1 · será conectado ao backend após aprovação",
            color = ApexColors.Slate400,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun Section(titulo: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(
            titulo.uppercase(),
            fontSize = 11.sp, fontWeight = FontWeight.Bold,
            color = ApexColors.Slate500,
            letterSpacing = 1.sp,
        )
        Spacer(Modifier.height(6.dp))
        Card(shape = RoundedCornerShape(16.dp)) { Column { content() } }
    }
}

@Composable
private fun Row(icon: ImageVector, texto: String, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = ApexColors.Blue600)
        Spacer(Modifier.width(12.dp))
        Text(texto, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Icon(Icons.Outlined.ChevronRight, null, tint = ApexColors.Slate400)
    }
}
