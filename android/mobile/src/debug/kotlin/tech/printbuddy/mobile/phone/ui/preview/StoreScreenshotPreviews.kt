package tech.printbuddy.mobile.phone.ui.preview

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

private const val STORE_BG = 0xFF0A0F12
private const val DEV_PHONE = "spec:width=1080px,height=1920px,dpi=420"
private const val DEV_TABLET7 = "spec:width=1200px,height=1920px,dpi=320"
private const val DEV_TABLET10 = "spec:width=1600px,height=2560px,dpi=320"

@Preview(name = "phone", device = DEV_PHONE, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StorePhone01Printers() = PrintersDashboardPreview()

@Preview(name = "phone", device = DEV_PHONE, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StorePhone02PrinterDetail() = PrinterDetailPreview()

@Preview(name = "phone", device = DEV_PHONE, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StorePhone03Queue() = QueuePreview()

@Preview(name = "phone", device = DEV_PHONE, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StorePhone04Filaments() = FilamentsPreview()

@Preview(name = "phone", device = DEV_PHONE, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StorePhone05GyroidVault() = GyroidVaultPreview()

@Preview(name = "phone", device = DEV_PHONE, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StorePhone06Statistics() = StatsPreview()

@Preview(name = "tablet7", device = DEV_TABLET7, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StoreTablet701Printers() = PrintersDashboardPreview()

@Preview(name = "tablet7", device = DEV_TABLET7, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StoreTablet702PrinterDetail() = PrinterDetailPreview()

@Preview(name = "tablet7", device = DEV_TABLET7, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StoreTablet703Queue() = QueuePreview()

@Preview(name = "tablet7", device = DEV_TABLET7, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StoreTablet704Filaments() = FilamentsPreview()

@Preview(name = "tablet7", device = DEV_TABLET7, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StoreTablet705GyroidVault() = GyroidVaultPreview()

@Preview(name = "tablet7", device = DEV_TABLET7, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StoreTablet706Statistics() = StatsPreview()

@Preview(name = "tablet10", device = DEV_TABLET10, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StoreTablet1001Printers() = PrintersDashboardPreview()

@Preview(name = "tablet10", device = DEV_TABLET10, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StoreTablet1002PrinterDetail() = PrinterDetailPreview()

@Preview(name = "tablet10", device = DEV_TABLET10, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StoreTablet1003Queue() = QueuePreview()

@Preview(name = "tablet10", device = DEV_TABLET10, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StoreTablet1004Filaments() = FilamentsPreview()

@Preview(name = "tablet10", device = DEV_TABLET10, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StoreTablet1005GyroidVault() = GyroidVaultPreview()

@Preview(name = "tablet10", device = DEV_TABLET10, showBackground = true, backgroundColor = STORE_BG)
@Composable
fun StoreTablet1006Statistics() = StatsPreview()
