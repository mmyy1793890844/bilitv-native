package com.kirin.bilitv.ui.shell

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kirin.bilitv.R
import com.kirin.bilitv.core.image.BiliImageSizing
import com.kirin.bilitv.core.image.buildOwnerAvatarRequest
import com.kirin.bilitv.core.storage.UserSession
import com.kirin.bilitv.ui.focus.BiliFocusableSurface
import com.kirin.bilitv.ui.i18n.convertChineseText
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.V3Colors

/**
 * UI v3 侧栏：粉紫玻璃圆角胶囊，顶部 B 徽标 + BiliTV，5 个「图标 + 文字」导航，
 * 底部固定「我的」头像入口。尺寸按 1280 逻辑稿换算到 960dp 画布（×0.75）。
 */
@Composable
internal fun AppSidebar(
  selectedDestination: AppDestination,
  accountSelected: Boolean,
  userSession: UserSession,
  autoConfirmOnFocus: Boolean,
  accountFocusRequester: FocusRequester,
  navFocusRequesters: Map<AppDestination, FocusRequester>,
  onAccountSelected: () -> Unit,
  onDestinationSelected: (AppDestination) -> Unit,
  shouldAutoConfirmDestination: (AppDestination) -> Boolean,
  onMoveRight: (AppDestination) -> Boolean,
) {
  val sidebarDestinations = listOf(
    AppDestination.Recommend,
    AppDestination.Featured,
    AppDestination.Search,
    AppDestination.History,
    AppDestination.Settings,
  )
  val sidebarShape = RoundedCornerShape(22.dp)

  Box(
    modifier = Modifier
      .width(90.dp)
      .fillMaxHeight()
      .padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .clip(sidebarShape)
        .background(
          Brush.verticalGradient(
            0f to Color(0xFF3D2038),
            0.42f to Color(0xFF341B31),
            1f to Color(0xFF271528),
          ),
        )
        .border(BorderStroke(1.dp, Color(0x26FFFFFF)), sidebarShape)
        .padding(start = 7.dp, end = 7.dp, top = 11.dp, bottom = 9.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // 品牌徽标：粉色渐变圆角方块 B + BiliTV 字标
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
          modifier = Modifier
            .size(31.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFFFA8C4), Color(0xFFFB7299)))),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "B",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Black,
          )
        }
        Spacer(Modifier.height(5.dp))
        Text(
          text = "BiliTV",
          color = Color(0xFFF6F1F5),
          fontSize = 8.sp,
          fontWeight = FontWeight.Black,
          letterSpacing = 1.3.sp,
                  )
      }
      Spacer(Modifier.height(23.dp))

      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        sidebarDestinations.forEach { destination ->
          AppNavItem(
            destination = destination,
            label = destination.v3Label(),
            selected = !accountSelected && selectedDestination == destination,
            autoConfirmOnFocus = shouldAutoConfirmDestination(destination),
            modifier = Modifier.focusRequester(navFocusRequesters.getValue(destination)),
            onClick = { onDestinationSelected(destination) },
            onMoveRight = { onMoveRight(destination) },
          )
        }
      }

      Spacer(Modifier.weight(1f))

      AccountNavItem(
        selected = accountSelected,
        userSession = userSession,
        autoConfirmOnFocus = autoConfirmOnFocus,
        modifier = Modifier.focusRequester(accountFocusRequester),
        onClick = onAccountSelected,
        onMoveRight = { onMoveRight(selectedDestination) },
      )
    }
  }
}

private fun AppDestination.v3Label(): String = when (this) {
  AppDestination.Recommend -> "推荐"
  AppDestination.Featured -> "精选"
  AppDestination.Search -> "搜索"
  AppDestination.History -> "片单"
  AppDestination.Settings -> "设置"
  AppDestination.Dynamic -> "动态"
}

@Composable
private fun AppNavItem(
  destination: AppDestination,
  label: String,
  selected: Boolean,
  autoConfirmOnFocus: Boolean,
  modifier: Modifier,
  onClick: () -> Unit,
  onMoveRight: () -> Boolean,
) {
  var focused by remember { mutableStateOf(false) }
  val shape = RoundedCornerShape(15.dp)
  val restingBg = if (selected) Color(0x33FB7299) else Color.Transparent
  val restingBorder = if (selected) Color(0x30FFFFFF) else Color.Transparent
  BiliFocusableSurface(
    modifier = modifier
      .width(64.dp)
      .height(48.dp)
      .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
          onMoveRight()
        } else {
          false
        }
      },
    shape = shape,
    scaleOnFocus = true,
    shadowOnFocus = false,
    focusedScale = 1.04f,
    focusedBorderColor = Color(0xE6FB7299),
    restingBorderColor = restingBorder,
    focusedBorderWidth = 1.5.dp,
    restingBorderWidth = 1.dp,
    focusedBackgroundColor = Color(0x4DFB7299),
    restingBackgroundColor = restingBg,
    onClick = onClick,
    onFocusChanged = { focused = it },
    onFocused = {
      if (autoConfirmOnFocus && !selected) onClick()
    },
  ) {
    if (selected) {
      // 左侧选中指示条（对应原型侧栏选中态竖条）
      Box(
        modifier = Modifier
          .offset(x = (-1).dp, y = 13.dp)
          .width(2.5.dp)
          .height(22.dp)
          .clip(RoundedCornerShape(2.dp))
          .background(Color(0xFFFFA8C4)),
      )
    }
    Column(
      modifier = Modifier.fillMaxSize(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Icon(
        painter = painterResource(destination.iconRes),
        contentDescription = label,
        tint = if (selected || focused) Color(0xFFF6F1F5) else Color(0xFFB5A5B3),
        modifier = Modifier.size(18.dp),
      )
      Spacer(Modifier.height(3.dp))
      Text(
        text = label,
        color = if (selected || focused) Color(0xFFF6F1F5) else Color(0xFFB5A5B3),
        fontSize = 9.5.sp,
        lineHeight = 11.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        maxLines = 1,
              )
    }
  }
}

@Composable
private fun AccountNavItem(
  selected: Boolean,
  userSession: UserSession,
  autoConfirmOnFocus: Boolean,
  modifier: Modifier,
  onClick: () -> Unit,
  onMoveRight: () -> Boolean,
) {
  var focused by remember { mutableStateOf(false) }
  val shape = RoundedCornerShape(15.dp)
  BiliFocusableSurface(
    modifier = modifier
      .width(64.dp)
      .height(52.dp)
      .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
          onMoveRight()
        } else {
          false
        }
      },
    shape = shape,
    scaleOnFocus = true,
    shadowOnFocus = false,
    focusedScale = 1.04f,
    focusedBorderColor = Color(0xE6FB7299),
    restingBorderColor = if (selected) Color(0x30FFFFFF) else Color.Transparent,
    focusedBorderWidth = 1.5.dp,
    restingBorderWidth = 1.dp,
    focusedBackgroundColor = Color(0x40FB7299),
    restingBackgroundColor = if (selected) Color(0x33FB7299) else Color.Transparent,
    onClick = onClick,
    onFocusChanged = { focused = it },
    onFocused = {
      if (autoConfirmOnFocus && !selected) onClick()
    },
  ) {
    Column(
      modifier = Modifier.fillMaxSize(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      AccountAvatar(userSession = userSession, focused = focused || selected)
      Spacer(Modifier.height(3.dp))
      Text(
        text = "我的",
        color = Color(0xFFF6F1F5),
        fontSize = 9.5.sp,
        lineHeight = 11.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
              )
    }
  }
}

@Composable
private fun AccountAvatar(userSession: UserSession, focused: Boolean) {
  val context = LocalContext.current
  val performancePolicy = LocalBiliPerformancePolicy.current
  val accountAvatarRequestSizePx = if (performancePolicy.lowSpecMode) {
    performancePolicy.ownerAvatarSizePx
  } else {
    BiliImageSizing.AccountAvatarSizePx
  }
  val fallbackPainter = ColorPainter(Color(0xFF4A2C45))
  val face = userSession.face.orEmpty()
  val ringColor = if (focused) Color(0xFFFB7299) else Color(0x59FFFFFF)

  Box(contentAlignment = Alignment.Center) {
    Box(
      modifier = Modifier
        .size(32.dp)
        .clip(CircleShape)
        .background(Brush.linearGradient(listOf(Color(0xFFFFA8C4), Color(0xFFFB7299)))),
      contentAlignment = Alignment.Center,
    ) {
      if (userSession.isLoggedIn && face.isNotBlank()) {
        val request = remember(
          context,
          face,
          accountAvatarRequestSizePx,
          performancePolicy.ownerAvatarRgb565Enabled,
          performancePolicy.imageMemoryCacheEnabled,
        ) {
          buildOwnerAvatarRequest(
            context = context,
            url = face,
            sizePx = accountAvatarRequestSizePx,
            allowRgb565 = performancePolicy.ownerAvatarRgb565Enabled,
            memoryCacheEnabled = performancePolicy.imageMemoryCacheEnabled,
          )
        }
        AsyncImage(
          model = request,
          contentDescription = userSession.uname?.let { name -> convertChineseText(name) } ?: stringResource(R.string.account_logged_in_default),
          contentScale = ContentScale.Crop,
          placeholder = fallbackPainter,
          error = fallbackPainter,
          modifier = Modifier
            .size(28.dp)
            .clip(CircleShape),
        )
      } else {
        Text(
          text = "我",
          color = Color.White,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
        )
      }
    }
    Box(
      modifier = Modifier
        .size(32.dp)
        .clip(CircleShape)
        .border(1.3.dp, ringColor, CircleShape),
    )
  }
}