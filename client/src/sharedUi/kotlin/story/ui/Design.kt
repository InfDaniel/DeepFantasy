package story.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val Paper = Color(0xfff7f7f4)
internal val Ink = Color(0xff25312f)
internal val Muted = Color(0xff68716d)
internal val Accent = Color(0xff27665d)
internal val Tint = Color(0xffe6eeea)
private val Rail = Color(0xffefefeb)
internal val Line = Color(0xffe3e6e1)
private val Outline = Color(0xffb9c2bb)
internal val LocalDesktop = staticCompositionLocalOf { false }
internal val LocalCompact = staticCompositionLocalOf { false }
internal val LocalReadingSize = staticCompositionLocalOf { 19 }
internal val CardShape: RoundedCornerShape @Composable get() = RoundedCornerShape(if (LocalCompact.current) 12.dp else 16.dp)
internal val ControlShape: RoundedCornerShape @Composable get() = RoundedCornerShape(if (LocalCompact.current) 7.dp else 11.dp)

@OptIn(ExperimentalMaterialApi::class)
@Composable
internal fun FantasyTheme(content: @Composable () -> Unit) {
    val compact = LocalCompact.current
    @Suppress("DEPRECATION")
    androidx.compose.runtime.CompositionLocalProvider(LocalMinimumInteractiveComponentEnforcement provides !compact) {
    MaterialTheme(
    colors = lightColors(primary = Accent, primaryVariant = Color(0xff204f48), secondary = Accent,
        background = Paper, surface = Color.White, onBackground = Ink, onSurface = Ink, error = Color(0xffae403c)),
    typography = Typography(
        body1 = TextStyle(fontSize = if (compact) 14.sp else 15.sp, lineHeight = if (compact) 21.sp else 23.sp),
        body2 = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
        button = TextStyle(fontSize = if (compact) 13.sp else 14.sp, fontWeight = FontWeight.SemiBold),
        caption = TextStyle(fontSize = 12.sp, lineHeight = 18.sp)
    ),
    shapes = Shapes(small = ControlShape, medium = CardShape, large = RoundedCornerShape(24.dp)),
    content = content
    )
    }
}

@Composable
internal fun PageTitle(title: String, description: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val compact = LocalCompact.current
        Text(title, Modifier.semantics { heading() }, fontSize = if (compact) 23.sp else 28.sp,
            lineHeight = if (compact) 30.sp else 36.sp,
            fontWeight = FontWeight.Bold, color = Ink)
        if (description != null) Text(description, color = Muted)
    }
}

@Composable
internal fun SectionTitle(title: String) = Text(title, fontSize = if (LocalCompact.current) 15.sp else 17.sp,
    fontWeight = FontWeight.SemiBold, color = Ink)

@Composable
internal fun Field(value: String, onChange: (String) -> Unit, label: String, lines: Int = 1,
    transform: VisualTransformation = VisualTransformation.None, enabled: Boolean = true) {
    if (LocalCompact.current) {
        val interaction = remember { MutableInteractionSource() }
        val focused by interaction.collectIsFocusedAsState()
        val shape = ControlShape
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = if (focused) Accent else Muted, style = MaterialTheme.typography.body2)
            BasicTextField(value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label },
                enabled = enabled, singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 8,
                interactionSource = interaction, visualTransformation = transform,
                textStyle = MaterialTheme.typography.body1.copy(color = if (enabled) Ink else Muted),
                cursorBrush = SolidColor(Accent), decorationBox = { input ->
                    Box(Modifier.fillMaxWidth().heightIn(min = 34.dp).background(Color.White, shape)
                        .border(1.dp, if (focused) Accent else Line, shape)
                        .padding(horizontal = 10.dp, vertical = 6.dp), contentAlignment = Alignment.CenterStart) {
                        input()
                    }
                })
        }
    } else {
        OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), enabled = enabled,
            label = { Text(label) }, singleLine = lines == 1, minLines = lines,
            maxLines = if (lines == 1) 1 else 8, shape = ControlShape, visualTransformation = transform,
            colors = TextFieldDefaults.outlinedTextFieldColors(backgroundColor = Color.White,
                unfocusedBorderColor = Outline, unfocusedLabelColor = Muted))
    }
}

@Composable
internal fun Act(text: String, enabled: Boolean = true, icon: Glyph? = null,
    modifier: Modifier = Modifier, onClick: () -> Unit) = Button(
    onClick, modifier.heightIn(min = if (LocalCompact.current) 34.dp else 44.dp),
    enabled = enabled, shape = ControlShape, elevation = null,
    contentPadding = PaddingValues(horizontal = if (LocalCompact.current) 12.dp else 15.dp,
        vertical = if (LocalCompact.current) 5.dp else 9.dp)
) {
    if (icon != null) { Symbol(icon, Modifier.size(17.dp)); Spacer(Modifier.width(8.dp)) }
    Text(text)
}

@Composable
internal fun Secondary(text: String, onClick: () -> Unit, enabled: Boolean = true) = OutlinedButton(
    onClick, Modifier.heightIn(min = if (LocalCompact.current) 34.dp else 44.dp), enabled = enabled,
    shape = ControlShape, border = BorderStroke(1.dp, if (LocalCompact.current) Line else Outline),
    colors = ButtonDefaults.outlinedButtonColors(backgroundColor = Color.White, contentColor = Ink),
    contentPadding = PaddingValues(horizontal = 13.dp, vertical = if (LocalCompact.current) 5.dp else 8.dp)
) { Text(text) }

@Composable
internal fun Link(text: String, onClick: () -> Unit) =
    TextButton(onClick, Modifier.heightIn(min = if (LocalCompact.current) 34.dp else 44.dp)) { Text(text) }

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) = Surface(
    Modifier.fillMaxWidth(), color = Color.White, shape = CardShape
) {
    val compact = LocalCompact.current
    Column(Modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 14.dp), content = content)
}

@Composable
internal fun WorldChoice(title: String, selected: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(ControlShape).background(if (selected) Tint else Color.Transparent)
        .selectable(selected, role = Role.RadioButton, onClick = choose)
        .heightIn(min = if (LocalCompact.current) 36.dp else 46.dp).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null)
        Text(title, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
internal fun Notice(text: String, error: Boolean = false) {
    val fill = if (error) Color(0xffffedf1) else Tint
    val foreground = if (error) MaterialTheme.colors.error else Accent
    Row(Modifier.fillMaxWidth().clip(ControlShape).background(fill).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        Symbol(Glyph.Info, Modifier.size(19.dp), foreground)
        Text(text, style = MaterialTheme.typography.body2, color = foreground)
    }
}

@Composable
internal fun Badge(text: String, active: Boolean = false) {
    Text(text, Modifier.clip(CircleShape).background(if (active) Tint else Rail).padding(horizontal = 9.dp, vertical = 4.dp),
        color = if (active) Accent else Muted, style = MaterialTheme.typography.caption, fontWeight = FontWeight.Medium)
}

@Composable
internal fun Tabs(items: List<String>, selected: Int, pick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { i, title ->
            val active = i == selected
            Box(Modifier.clip(ControlShape).background(if (active) Tint else Color.Transparent)
                .selectable(active, role = Role.Tab, onClick = { pick(i) })
                .heightIn(min = if (LocalCompact.current) 33.dp else 44.dp)
                .padding(horizontal = 11.dp, vertical = if (LocalCompact.current) 5.dp else 8.dp), contentAlignment = Alignment.Center) {
                Text(title, color = if (active) Accent else Muted, style = MaterialTheme.typography.body2,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium)
            }
        }
    }
}

internal enum class Glyph {
    Brand, Library, Worlds, Settings, Plus, Join, Arrow, Back, History, Person, Info, More,
    Search, Close, Spark, Type, Usage, Folder, Link
}

@Composable
internal fun Symbol(glyph: Glyph, modifier: Modifier = Modifier.size(20.dp), color: Color = LocalContentColor.current) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            val stroke = Stroke(1.65f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun trace(vararg points: Float) {
                val p = Path().apply {
                    moveTo(points[0], points[1])
                    for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
                }
                drawPath(p, color, style = stroke)
            }
            when (glyph) {
                Glyph.Brand -> {
                    val doorway = Path().apply {
                        moveTo(5f,21f); lineTo(5f,11f); cubicTo(5f,1f,18f,1f,18f,11f); lineTo(18f,21f)
                        lineTo(14f,21f); lineTo(14f,11f); lineTo(9f,14f); lineTo(9f,21f); close()
                    }
                    drawPath(doorway, color)
                    val star = Path().apply {
                        moveTo(19f,2f); lineTo(20f,5f); lineTo(23f,6f); lineTo(20f,7f)
                        lineTo(19f,10f); lineTo(18f,7f); lineTo(15f,6f); lineTo(18f,5f); close()
                    }
                    drawPath(star, color)
                }
                Glyph.Library -> {
                    trace(3f,4f,8f,4f,8f,19f,3f,19f,3f,4f)
                    trace(8f,6f,13f,6f,13f,19f,8f,19f)
                    trace(14f,6f,18f,4.5f,22f,17.5f,18f,19f,14f,6f)
                }
                Glyph.Worlds -> {
                    trace(2.5f,8f,12f,3f,21.5f,8f,12f,13f,2.5f,8f)
                    trace(3f,12f,12f,17f,21f,12f); trace(3f,16f,12f,21f,21f,16f)
                }
                Glyph.Settings -> {
                    trace(3f,6f,21f,6f); trace(3f,12f,21f,12f); trace(3f,18f,21f,18f)
                    trace(8f,3.5f,8f,8.5f); trace(16f,9.5f,16f,14.5f); trace(10f,15.5f,10f,20.5f)
                }
                Glyph.Plus -> { trace(5f,12f,19f,12f); trace(12f,5f,12f,19f) }
                Glyph.Join -> { trace(12f,4f,20f,4f,20f,20f,12f,20f); trace(3f,12f,15f,12f); trace(11f,8f,15f,12f,11f,16f) }
                Glyph.Arrow -> { trace(4f,12f,20f,12f); trace(14f,6f,20f,12f,14f,18f) }
                Glyph.Back -> { trace(20f,12f,4f,12f); trace(10f,6f,4f,12f,10f,18f) }
                Glyph.History -> { drawCircle(color,8.5f,Offset(12f,12f),style = stroke); trace(12f,7f,12f,12f,16f,14f) }
                Glyph.Person -> {
                    drawCircle(color,3.2f,Offset(12f,7f),style = stroke)
                    drawRoundRect(color,Offset(5f,13f),Size(14f,7f),CornerRadius(3.5f),style = stroke)
                }
                Glyph.Info -> { drawCircle(color,9f,Offset(12f,12f),style = stroke); trace(12f,11f,12f,16f); drawCircle(color,1f,Offset(12f,7.5f)) }
                Glyph.More -> for (x in listOf(5f,12f,19f)) drawCircle(color,1.35f,Offset(x,12f))
                Glyph.Search -> { drawCircle(color, 6f, Offset(10.5f,10.5f), style = stroke); trace(15f,15f,21f,21f) }
                Glyph.Close -> { trace(6f,6f,18f,18f); trace(6f,18f,18f,6f) }
                Glyph.Spark -> {
                    trace(11f,2.5f,13.5f,9f,20f,11.5f,13.5f,14f,11f,20.5f,8.5f,14f,2f,11.5f,8.5f,9f,11f,2.5f)
                    trace(20f,2f,20f,7f); trace(17.5f,4.5f,22.5f,4.5f)
                }
                Glyph.Type -> { trace(4f,19f,10f,5f,16f,19f); trace(6.5f,13.5f,13.5f,13.5f); trace(17f,11f,21.5f,11f); trace(19.25f,11f,19.25f,19f) }
                Glyph.Usage -> { trace(4f,4f,4f,20f,21f,20f); trace(9f,16f,9f,11f); trace(14f,16f,14f,6f); trace(19f,16f,19f,9f) }
                Glyph.Folder -> { trace(3f,7f,3f,19f,21f,19f,21f,8f,12f,8f,9f,5f,3f,5f,3f,7f) }
                Glyph.Link -> {
                    trace(9f,8f,7f,6f,4f,8f,4f,12f,8f,16f,11f,16f,13f,14f)
                    trace(15f,16f,17f,18f,20f,16f,20f,12f,16f,8f,13f,8f,11f,10f)
                    trace(9f,15f,15f,9f)
                }
            }
        }
    }
}

@Composable
internal fun SearchBox(value: String, update: (String) -> Unit, prompt: String, clear: String,
    modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(9.dp)
    BasicTextField(value, update, modifier.semantics { contentDescription = prompt }, singleLine = true,
        interactionSource = interaction, textStyle = MaterialTheme.typography.body2.copy(color = Ink),
        cursorBrush = SolidColor(Accent), decorationBox = { input ->
            Row(Modifier.fillMaxWidth().heightIn(min = if (LocalDesktop.current) 36.dp else 44.dp)
                .background(if (focused) Color.White else Color(0xfff1f3ef), shape)
                .border(1.dp, if (focused) Accent else Line, shape).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Symbol(Glyph.Search, Modifier.size(16.dp), Muted)
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(prompt, style = MaterialTheme.typography.body2, color = Muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    input()
                }
                if (value.isNotEmpty()) IconButton(onClick = { update("") }, modifier = Modifier.size(26.dp)) {
                    IconGlyph(Glyph.Close, clear)
                }
            }
        })
}

internal data class Destination(val id: String, val label: String, val icon: Glyph)

@Composable
internal fun Brand() {
    val compact = LocalCompact.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(if (compact) 27.dp else 33.dp).clip(ControlShape).background(Accent), contentAlignment = Alignment.Center) {
            Symbol(Glyph.Brand, Modifier.size(if (compact) 19.dp else 23.dp), Color.White)
        }
        Text("DeepFantasy", fontSize = if (compact) 15.sp else 17.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1)
    }
}

@Composable
internal fun WorkspaceRail(destinations: List<Destination>, selected: String, choose: (String) -> Unit,
    create: String, join: String, reconnect: String?) {
    val compact = LocalCompact.current
    Row(Modifier.width(if (compact) 174.dp else 202.dp).fillMaxHeight().background(Rail)) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(if (compact) 12.dp else 16.dp)) {
            Box(Modifier.padding(start = 3.dp, top = 5.dp)) { Brand() }
            Spacer(Modifier.height(if (compact) 17.dp else 24.dp))
            Act(create, icon = Glyph.Plus, modifier = Modifier.fillMaxWidth()) { choose("create") }
            Spacer(Modifier.height(7.dp))
            RailItem(Destination("join", join, Glyph.Join), selected == "join", choose)
            Spacer(Modifier.height(15.dp))
            Divider(color = Line)
            Spacer(Modifier.height(14.dp))
            destinations.forEach { RailItem(it, selected == it.id, choose) }
            if (reconnect != null) {
                Spacer(Modifier.height(14.dp))
                Divider(color = Line)
                Spacer(Modifier.height(8.dp))
                RailItem(Destination("reconnect", reconnect, Glyph.History), false, choose)
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Color.Transparent))
    }
}

@Composable
private fun RailItem(destination: Destination, selected: Boolean, choose: (String) -> Unit) {
    val color = if (selected) Accent else Muted
    Row(Modifier.fillMaxWidth().clip(ControlShape).background(if (selected) Tint else Color.Transparent)
        .selectable(selected, role = Role.Tab, onClick = { choose(destination.id) })
        .heightIn(min = if (LocalCompact.current) 35.dp else 46.dp)
        .padding(horizontal = 11.dp, vertical = if (LocalCompact.current) 5.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Symbol(destination.icon, Modifier.size(if (LocalCompact.current) 17.dp else 20.dp), color)
        Text(destination.label, fontSize = if (LocalCompact.current) 13.sp else 14.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
    }
}

@Composable
internal fun MobileNav(destinations: List<Destination>, selected: String, choose: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White)) {
        Divider(color = Line)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            destinations.forEach { item ->
                val active = item.id == selected
                val color = if (active) Accent else Muted
                Column(Modifier.weight(1f).clip(ControlShape).selectable(active, role = Role.Tab, onClick = { choose(item.id) })
                    .heightIn(min = 54.dp).padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
                    Box(Modifier.clip(CircleShape).background(if (active) Tint else Color.Transparent)
                        .padding(horizontal = 14.dp, vertical = 3.dp)) { Symbol(item.icon, Modifier.size(19.dp), color) }
                    Text(item.label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun WorkspaceHeader(label: String, wide: Boolean, backLabel: String?, back: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Paper)) {
        Row(Modifier.fillMaxWidth().heightIn(min = if (LocalCompact.current) 42.dp else 58.dp)
            .padding(horizontal = if (wide) 24.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (backLabel != null) {
                IconButton(back) { IconGlyph(Glyph.Back, backLabel) }
                Text(label, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else if (wide) {
                Text(label, color = Muted, fontWeight = FontWeight.Medium)
            } else {
                Box(Modifier.padding(start = 5.dp)) { Brand() }
            }
        }
        Divider(color = Line)
    }
}

@Composable
internal fun IconGlyph(glyph: Glyph, label: String) {
    Box(Modifier.semantics { contentDescription = label }) { Symbol(glyph, color = Muted) }
}
