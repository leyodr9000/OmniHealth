package com.omnihealth.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class HealthConnectRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Column(Modifier.padding(24.dp)) {
                    Text("青禾健康 · 数据使用说明", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "只有在你主动连接并授予读取权限后，本应用才从 Health Connect 读取你选择的步数和睡眠记录，" +
                            "用于在本机显示日摘要。读取内容保存在本机 Room 数据库；当前版本未实现应用主动上传路径，" +
                            "manifest 未声明 INTERNET 权限。撤回权限后，后续读取会受权限检查阻止；此前导入的本地副本不会自动删除，" +
                            "可在 Android 系统应用信息中清除此应用数据移除。",
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    Text(
                        "饮食、饮水、体重、心情备注、手工心率/睡眠和训练记录也保存在本机数据库。" +
                            "当前版本不声明网络权限，Android 备份配置排除本应用数据；清除此应用数据会移除本地记录。",
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }
    }
}
