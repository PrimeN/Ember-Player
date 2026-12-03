package app.ember.player

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.ember.tv.player.*

@Composable
internal fun DeviceMediaRow(file:DeviceFile,modifier:Modifier=Modifier,selected:Boolean=false,compact:Boolean=false,click:()->Unit) {
    val context=LocalContext.current
    val preview by produceState(BrowserPreview(),file.uri,file.size,file.modified) {
        value = DeviceThumbnails.preview(context, file) { !PrivateMedia.hidden(file.uri.toString()) || PrivateMedia.unlocked.value }
    }
    PlayerFileRow(file.name,file.directory,modifier,selected,preview,DeviceThumbnails.audio(file.name),compact=compact,click=click)
}

@Composable
internal fun NetworkMediaRow(account:NetworkAccount,path:String,entry:NetworkEntry,selected:Boolean,click:()->Unit) {
    val context=LocalContext.current
    val prefs=remember(context){app.ember.tv.data.Prefs(context)}
    val enabled=LocalNetworkMediaPreviews.current
    val preview by produceState(BrowserPreview(),account,path,entry,enabled) {
        value=BrowserPreview()
        if(enabled&&prefs.networkMediaPreviews&&!entry.directory&&entry.size>0)value=DeviceThumbnails.remote("${account.id}|${account.address}|${account.fingerprint}|$path|${entry.name}|${entry.size}",entry.name,
            NetworkFiles.resource(account,NetworkLocation.child(path,entry.name),entry.size),enabled={prefs.networkMediaPreviews})
    }
    PlayerFileRow(entry.name,entry.directory,selected=selected,preview=if(enabled)preview else BrowserPreview(),audio=DeviceThumbnails.audio(entry.name),compact=true,click=click)
}
