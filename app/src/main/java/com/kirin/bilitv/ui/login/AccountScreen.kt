package com.kirin.bilitv.ui.login

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.kirin.bilitv.R
import com.kirin.bilitv.core.auth.AuthRepository
import com.kirin.bilitv.core.auth.TvLoginPollResult
import com.kirin.bilitv.core.image.buildOwnerAvatarRequest
import com.kirin.bilitv.core.storage.UserSession
import com.kirin.bilitv.ui.home.V3FocusSurface
import com.kirin.bilitv.ui.theme.V3Colors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * UI v3 账号抽屉：右侧粉紫玻璃 Sheet（头像 / 昵称 / UID / 会员状态 + 快捷入口），
 * 未登录时 Sheet 内显示 TV 扫码登录。背景保持 V3 深色氛围。
 */
@Composable
fun AccountScreen(
  userSession: UserSession,
  authRepository: AuthRepository,
  onClose: () -> Unit = {},
) {
  if (userSession.isLoggedIn) {
    LaunchedEffect(userSession.face, userSession.uname, userSession.isLoggedIn) {
      if (userSession.isLoggedIn && (userSession.face.isNullOrBlank() || userSession.uname.isNullOrBlank())) {
        runCatching {
          authRepository.refreshUserProfile()
        }
      }
    }
  }

  val closeRequester = remember { FocusRequester() }
  val firstMenuRequester = remember { FocusRequester() }
  val scope = rememberCoroutineScope()
  LaunchedEffect(userSession.isLoggedIn) {
    withFrameNanos { }
    val requester = if (userSession.isLoggedIn) firstMenuRequester else closeRequester
    runCatching { requester.requestFocus() }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      // 轻蒙层，保留底层推荐/精选页面可见，不再整屏漆黑。
      .background(Color(0x26000000)),
  ) {
    Column(
      modifier = Modifier
        .align(Alignment.CenterEnd)
        .padding(top = 8.dp, bottom = 8.dp, end = 8.dp)
        .width(336.dp)
        .fillMaxHeight()
        .clip(RoundedCornerShape(18.dp))
        .background(
          Brush.verticalGradient(listOf(Color(0xE62E1C2F), Color(0xEB1C121F))),
        )
        .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(18.dp))
        .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "我的",
            color = Color(0xFFFFA4C1),
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
          )
          Text(
            text = if (userSession.isLoggedIn) "账号" else "扫码登录",
            color = V3Colors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Black,
          )
        }
        V3FocusSurface(
          modifier = Modifier
            .height(27.dp)
            .focusRequester(closeRequester),
          shape = RoundedCornerShape(8.dp),
          restingBg = Color(0x1FFFFFFF),
          focusedBg = Color(0x40FB7299),
          restingBorderColor = Color(0x26FFFFFF),
          focusedBorderColor = V3Colors.Pink,
          focusedScale = 1.04f,
          onClick = onClose,
        ) {
          Row(
            modifier = Modifier
              .height(27.dp)
              .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(text = "收起", color = V3Colors.TextPrimary, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
          }
        }
      }
      Spacer(Modifier.height(12.dp))

      if (userSession.isLoggedIn) {
        LoggedInSheetContent(
          userSession = userSession,
          firstMenuRequester = firstMenuRequester,
          onLogout = {
            scope.launch {
              runCatching { authRepository.clearSession() }
              onClose()
            }
          },
        )
      } else {
        V3QrLoginSheet(
          authRepository = authRepository,
          onLoggedIn = onClose,
        )
      }
      Spacer(Modifier.weight(1f))
      Text(
        text = if (userSession.isLoggedIn) {
          "退出登录只清除本机登录态，不会删除 B 站账号里的历史与收藏"
        } else {
          "使用哔哩哔哩手机客户端扫码，登录后同步历史、收藏与大会员状态"
        },
        color = Color(0x66FFFFFF),
        fontSize = 7.5.sp,
        lineHeight = 10.sp,
      )
    }
  }
}

@Composable
private fun LoggedInSheetContent(
  userSession: UserSession,
  firstMenuRequester: FocusRequester,
  onLogout: () -> Unit,
) {
  val context = LocalContext.current
  val face = userSession.face.orEmpty()
  val request = remember(context, face) {
    if (face.isNotBlank()) {
      runCatching { buildOwnerAvatarRequest(context = context, url = face, sizePx = 180) }.getOrNull()
    } else {
      null
    }
  }

  // 头像 + 昵称 + UID / 会员
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(13.dp))
      .background(Color(0x14FFFFFF))
      .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(13.dp))
      .padding(11.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Box(
        modifier = Modifier
          .size(50.dp)
          .clip(CircleShape)
          .background(Color(0x33FB7299)),
        contentAlignment = Alignment.Center,
      ) {
        if (request != null) {
          AsyncImage(
            model = request,
            contentDescription = userSession.uname ?: "头像",
            contentScale = ContentScale.Crop,
            placeholder = ColorPainter(Color(0x33FB7299)),
            error = ColorPainter(Color(0x33FB7299)),
            modifier = Modifier
              .size(50.dp)
              .clip(CircleShape),
          )
        } else {
          Image(
            painter = painterResource(R.drawable.ic_nav_account),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
          )
        }
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = userSession.uname?.takeIf { it.isNotBlank() } ?: stringResource(R.string.account_logged_in_default),
          color = V3Colors.TextPrimary,
          fontSize = 14.sp,
          fontWeight = FontWeight.ExtraBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "UID ${userSession.mid?.toString().orEmpty()}",
          color = V3Colors.TextTertiary,
          fontSize = 8.5.sp,
          maxLines = 1,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(5.dp))
              .background(Color(0x33FB7299))
              .padding(horizontal = 5.dp, vertical = 1.5.dp),
          ) {
            Text(
              text = if (userSession.isVip) "大会员" else "普通用户",
              color = if (userSession.isVip) Color(0xFFFFC46B) else Color(0xFFFFB0CA),
              fontSize = 7.sp,
              fontWeight = FontWeight.Bold,
            )
          }
          Text(
            text = "已登录 · 历史与收藏自动同步",
            color = Color(0x87FFFFFF),
            fontSize = 7.5.sp,
          )
        }
      }
    }
  }
  Spacer(Modifier.height(10.dp))

  Text(
    text = "账号操作",
    color = V3Colors.TextTertiary,
    fontSize = 8.sp,
    fontWeight = FontWeight.Bold,
  )
  Spacer(Modifier.height(5.dp))
  V3SheetMenuRow(
    title = "退出登录",
    description = "清除本机登录态，下次需重新扫码",
    leading = "退",
    modifier = Modifier.focusRequester(firstMenuRequester),
    danger = true,
    onClick = onLogout,
  )
  Spacer(Modifier.height(8.dp))
  Text(
    text = "片单与设置已经在左侧栏，无需在这里重复进入",
    color = Color(0x66FFFFFF),
    fontSize = 7.5.sp,
  )
}

@Composable
private fun V3SheetMenuRow(
  title: String,
  description: String,
  leading: String,
  modifier: Modifier = Modifier,
  danger: Boolean = false,
  onClick: () -> Unit,
) {
  V3FocusSurface(
    modifier = modifier
      .fillMaxWidth()
      .height(46.dp),
    shape = RoundedCornerShape(11.dp),
    restingBg = Color(0x0CFFFFFF),
    focusedBg = if (danger) Color(0x33FF6B81) else Color(0x2EFB7299),
    restingBorderColor = Color(0x16FFFFFF),
    focusedBorderColor = if (danger) Color(0xFFFF8A9C) else V3Colors.Pink,
    focusedScale = 1.02f,
    onClick = onClick,
  ) {
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
      Box(
        modifier = Modifier
          .size(26.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(if (danger) Color(0x2EFF6B81) else Color(0x29FB7299)),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = leading,
          color = if (danger) Color(0xFFFFA3B0) else Color(0xFFFFB0CA),
          fontSize = 9.5.sp,
          fontWeight = FontWeight.ExtraBold,
        )
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          color = if (danger) Color(0xFFFFA3B0) else V3Colors.TextPrimary,
          fontSize = 10.5.sp,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = description,
          color = V3Colors.TextTertiary,
          fontSize = 7.5.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Text(text = "›", color = Color(0x66FFFFFF), fontSize = 14.sp)
    }
  }
}

@Composable
private fun V3QrLoginSheet(
  authRepository: AuthRepository,
  onLoggedIn: () -> Unit,
) {
  val coroutineScope = rememberCoroutineScope()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  var state by remember { mutableStateOf<QrLoginState>(QrLoginState.Loading) }

  fun generateQrCode() {
    state = QrLoginState.Loading
    coroutineScope.launch {
      state = try {
        val qrCode = authRepository.generateTvQrCode()
        QrLoginState.Waiting(
          authCode = qrCode.authCode,
          qrBitmap = createQrCodeBitmap(qrCode.url, QrCodeSizePx),
        )
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        QrLoginState.Error(error.message.orEmpty())
      }
    }
  }

  LaunchedEffect(Unit) {
    generateQrCode()
  }
  LaunchedEffect(state) {
    val waitingState = state as? QrLoginState.Waiting ?: return@LaunchedEffect
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      while (true) {
        delay(LoginPollIntervalMs)
        when (val result = authRepository.pollTvLogin(waitingState.authCode)) {
          TvLoginPollResult.Waiting -> Unit
          TvLoginPollResult.Scanned -> state = waitingState.copy(scanned = true)
          TvLoginPollResult.Expired -> {
            state = QrLoginState.Expired
            break
          }
          TvLoginPollResult.Success -> {
            state = QrLoginState.Success
            onLoggedIn()
            break
          }
          is TvLoginPollResult.Error -> {
            state = QrLoginState.Error(result.message)
            break
          }
        }
      }
    }
  }

  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(9.dp),
  ) {
    Box(
      modifier = Modifier
        .size(176.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(Color.White)
        .padding(12.dp),
      contentAlignment = Alignment.Center,
    ) {
      val bitmap = (state as? QrLoginState.Waiting)?.qrBitmap
      if (bitmap != null) {
        Image(
          bitmap = bitmap.asImageBitmap(),
          contentDescription = stringResource(R.string.login_qr_content_description),
          modifier = Modifier.fillMaxSize(),
        )
      } else {
        Text(
          text = if (state is QrLoginState.Loading) {
            stringResource(R.string.login_loading_short)
          } else {
            stringResource(R.string.login_qr_unavailable)
          },
          color = Color(0xFF20131C),
          fontSize = 10.sp,
          fontWeight = FontWeight.Bold,
        )
      }
    }
    val currentState = state
    Text(
      text = when (currentState) {
        QrLoginState.Loading -> stringResource(R.string.login_status_loading)
        is QrLoginState.Waiting -> if (currentState.scanned) {
          stringResource(R.string.login_status_scanned)
        } else {
          stringResource(R.string.login_status_waiting)
        }
        QrLoginState.Expired -> stringResource(R.string.login_status_expired)
        is QrLoginState.Error -> stringResource(R.string.login_status_error)
        QrLoginState.Success -> stringResource(R.string.login_status_success)
      },
      color = when (currentState) {
        is QrLoginState.Waiting -> if (currentState.scanned) V3Colors.Green else V3Colors.TextSecondary
        QrLoginState.Expired, is QrLoginState.Error -> Color(0xFFFF9DAD)
        else -> V3Colors.TextSecondary
      },
      fontSize = 9.sp,
      fontWeight = FontWeight.Medium,
    )
    if (state is QrLoginState.Error || state is QrLoginState.Expired) {
      V3FocusSurface(
        shape = RoundedCornerShape(9.dp),
        restingBg = Color(0x24FB7299),
        focusedBg = Color(0x40FB7299),
        restingBorderColor = Color(0x59FB7299),
        focusedBorderColor = V3Colors.Pink,
        onClick = ::generateQrCode,
      ) {
        Text(
          text = stringResource(R.string.login_qr_refresh),
          color = V3Colors.TextPrimary,
          fontSize = 9.sp,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
      }
    }
    Text(
      text = "打开哔哩哔哩 App → 我的 → 扫一扫",
      color = V3Colors.TextTertiary,
      fontSize = 8.sp,
    )
  }
}

private sealed interface QrLoginState {
  data object Loading : QrLoginState
  data class Waiting(
    val authCode: String,
    val qrBitmap: Bitmap,
    val scanned: Boolean = false,
  ) : QrLoginState
  data object Expired : QrLoginState
  data object Success : QrLoginState
  data class Error(val message: String) : QrLoginState
}

private const val LoginPollIntervalMs = 2_000L
private const val QrCodeSizePx = 360