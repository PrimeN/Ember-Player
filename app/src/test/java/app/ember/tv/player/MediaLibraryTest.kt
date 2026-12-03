package app.ember.tv.player

import android.content.Context
import android.content.pm.ProviderInfo
import android.net.Uri
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=android.app.Application::class)
class MediaLibraryTest {
    @Test fun skippedPrivateRowsDoNotHideTheRemainderOfTheIndex() {
        val db=database();val folder=DeviceFolder("content://device.files/tree/root","Root")
        val root=java.security.MessageDigest.getInstance("SHA-256").digest(folder.uri.toByteArray()).joinToString(""){"%02x".format(it)}
        MediaLibrary(app,{db},{listOf(folder)},{it.endsWith("/private")}).use {index->
            for(i in 0 until 220)db.execSQL("INSERT INTO media VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("id-$i",root,"content://device.files/tree/root/document/"+(if(i<30)"$i/private" else "$i"),"clip-%03d".format(i),"video/mp4",100L,i.toLong(),"generation"))
            val first=index.search("")
            assertEquals(100,first.entries.size);assertNotNull(first.nextOffset)
            val second=index.search("",first.nextOffset!!)
            assertEquals(90,second.entries.size);assertNull(second.nextOffset)
        }
    }
    private val app:Context get()=RuntimeEnvironment.getApplication()
    private fun database(name:String?=null):SupportSQLiteDatabase=FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(app).name(name)
        .callback(object:SupportSQLiteOpenHelper.Callback(1){override fun onCreate(db:SupportSQLiteDatabase){};override fun onUpgrade(db:SupportSQLiteDatabase,oldVersion:Int,newVersion:Int){}}).build()).writableDatabase
    @Test fun refreshSearchPrivacyAndRemovedFilesUseTheSameIndex() {
        val provider=DeviceTestProvider();provider.attachInfo(app,ProviderInfo().apply {authority="device.files";exported=true;grantUriPermissions=true;readPermission="android.permission.MANAGE_DOCUMENTS";writePermission="android.permission.MANAGE_DOCUMENTS"})
        ShadowContentResolver.registerProviderInternal("device.files",provider)
        val roots=mutableListOf(DeviceFolder("content://device.files/tree/root","Root"))
        var protectVideo=false
        MediaLibrary(app,{database()},{roots},{protectVideo&&it.endsWith("/video")}).use {index->
            index.refresh(roots,{}, {})
            val video = index.search("video").entries.single()
            assertTrue(index.search("notes").entries.isEmpty())
            protectVideo=true;assertTrue(index.search("video").entries.isEmpty())
            protectVideo=false
            provider.children=listOf("hidden")
            val missing = mutableSetOf<String>()
            val offline = DeviceFolder("content://offline.files/tree/offline", "Offline")
            assertFalse(index.refresh(listOf(offline) + roots, {}, { missing.addAll(it) }, {}))
            assertEquals(setOf(video.uri), missing)
            assertTrue(index.search("video").entries.isEmpty())
            assertEquals(1,index.search("hidden").entries.size)
            roots.clear();assertTrue(index.search("").entries.isEmpty())
        }
    }
    @Test fun interruptedRefreshInvalidatesAnyCatalogLoadedBeforePartialChanges() {
        MediaLibrary(app,{database()},{emptyList()},{false}).use {index->
            val revision=MediaLibrary.revision.get()
            index.refresh(emptyList(),{}, {})
            assertEquals(revision+1,MediaLibrary.revision.get())
            try {
                index.refresh(listOf(DeviceFolder("content://device.files/tree/root","Root")),{throw kotlinx.coroutines.CancellationException()}, {})
                fail("Expected cancellation")
            } catch(_:kotlinx.coroutines.CancellationException) {}
            assertEquals(revision+2,MediaLibrary.revision.get())
        }
    }
    @Test fun providerWithoutOffsetSupportStillPagesAllRows() {
        val provider=DeviceTestProvider();provider.attachInfo(app,ProviderInfo().apply {authority="device.files";exported=true;grantUriPermissions=true;readPermission="android.permission.MANAGE_DOCUMENTS";writePermission="android.permission.MANAGE_DOCUMENTS"})
        ShadowContentResolver.registerProviderInternal("device.files",provider)
        provider.children=List(451){"video"}
        val tree=Uri.parse("content://device.files/tree/root");val root=DeviceFiles.root(tree)
        val first=DeviceFiles.list(app,tree,root);val second=DeviceFiles.list(app,tree,root,first.nextOffset);val last=DeviceFiles.list(app,tree,root,second.nextOffset)
        assertEquals(200,first.entries.size);assertEquals(200,second.entries.size);assertEquals(51,last.entries.size)
        assertFalse(last.limited)
    }
    @Test fun searchTermsCannotInjectFtsSyntax() {
        assertEquals("\"hello\"* \"or\"* \"世界\"",MediaLibrary.terms("hello OR (世界*)\""))
        assertEquals("",MediaLibrary.terms("* - \""))
    }
    @Test fun sortingUsesTheWholeIndexAndKeepsStablePages() {
        val db=database()
        val folder=DeviceFolder("content://device.files/tree/root","Root")
        val root=java.security.MessageDigest.getInstance("SHA-256").digest(folder.uri.toByteArray()).joinToString(""){"%02x".format(it)}
        MediaLibrary(app,{db},{listOf(folder)},{false}).use {index->
            for(i in 0..204)db.execSQL("INSERT INTO media VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("id-$i",root,"content://device.files/tree/root/document/$i","clip-%03d".format(i),"video/mp4",100L,i.toLong(),"generation"))
            val first=index.search("clip",sort="modified")
            assertEquals("clip-204",first.entries.first().title)
            assertEquals(204L,first.modified[first.entries.first().key])
            val second=index.search("clip",first.nextOffset!!,"modified")
            assertEquals("clip-104",second.entries.first().title)
            assertTrue(first.entries.map {it.key}.toSet().intersect(second.entries.map {it.key}.toSet()).isEmpty())
            assertEquals("clip-000",index.search("clip",sort="name").entries.first().title)
            val last=index.search("clip",second.nextOffset!!,"modified")
            assertEquals(5,last.entries.size);assertNull(last.nextOffset)
        }
    }
    @Test fun naturalOrderingIsAppliedBeforePaginationAndUpdatesWhenFilesChange() {
        val db=database();val folder=DeviceFolder("content://device.files/tree/root","Root")
        val root=java.security.MessageDigest.getInstance("SHA-256").digest(folder.uri.toByteArray()).joinToString(""){"%02x".format(it)}
        MediaLibrary(app,{db},{listOf(folder)},{false}).use {index->
            for(i in 0..204)db.execSQL("INSERT INTO media VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("id-$i",root,"content://device.files/tree/root/document/$i","Episode $i","video/mp4",100L,i.toLong(),"generation"))
            val first=index.search("Episode");val second=index.search("Episode",first.nextOffset!!)
            assertEquals((0..99).map {"Episode $it"},first.entries.map {it.title})
            assertEquals((100..199).map {"Episode $it"},second.entries.map {it.title})
            db.execSQL("DELETE FROM media WHERE id='id-0'")
            db.execSQL("INSERT INTO media VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("id-0",root,"content://device.files/tree/root/document/0","Episode 1000","video/mp4",100L,0L,"generation"))
            assertEquals("Episode 1",index.search("Episode").entries.first().title)
        }
    }

    @Test fun cancelledScanCommitsItsCursorAndResumesAfterTheDatabaseIsReopened() {
        val provider=DeviceTestProvider();provider.attachInfo(app,ProviderInfo().apply {authority="device.files";exported=true;grantUriPermissions=true;readPermission="android.permission.MANAGE_DOCUMENTS";writePermission="android.permission.MANAGE_DOCUMENTS"})
        ShadowContentResolver.registerProviderInternal("device.files",provider)
        provider.children=List(451){"video"}
        val roots=listOf(DeviceFolder("content://device.files/tree/root","Root"))
        val name="checkpoint-${java.util.UUID.randomUUID()}.db"
        var generation=""
        val first=database(name)
        MediaLibrary(app,{first},{roots},{false}).use {index->
            try {index.refresh(roots,{}, {throw kotlinx.coroutines.CancellationException()});fail("Expected interruption")}catch(_:kotlinx.coroutines.CancellationException){}
            generation=first.query("SELECT generation FROM scan_roots").use {assertTrue(it.moveToFirst());it.getString(0)}
            first.query("SELECT offset,done FROM scan_queue").use {assertTrue(it.moveToFirst());assertEquals(200,it.getInt(0));assertEquals(0,it.getInt(1))}
        }
        val reopened=database(name)
        MediaLibrary(app,{reopened},{roots},{false}).use {index->
            var checked=false
            index.refresh(roots,{}, {
                reopened.query("SELECT generation FROM scan_roots").use {row->assertTrue(row.moveToFirst());assertEquals(generation,row.getString(0))};checked=true
            })
            assertTrue(checked)
            reopened.query("SELECT COUNT(*) FROM scan_queue").use {it.moveToFirst();assertEquals(0,it.getInt(0))}
            assertEquals(1,index.search("video").entries.size)
        }
        app.deleteDatabase(name)
    }

    @Test fun legacySearchTermsAreRebuiltForNonLatinNamesWithoutChangingTheirDisplay() {
        val db=database();val folder=DeviceFolder("content://device.files/tree/root","Root")
        val root=java.security.MessageDigest.getInstance("SHA-256").digest(folder.uri.toByteArray()).joinToString(""){"%02x".format(it)}
        MediaLibrary(app,{db},{listOf(folder)},{false})
        val cases=listOf("हिंदी कहानी" to "हिंदी","বাংলা ছবি" to "বাংলা","العَرَبِيَّة" to "العربية","Café movie" to "cafe")
        cases.forEachIndexed {i,(title,_)->
            db.execSQL("INSERT INTO media VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("id-$i",root,"content://device.files/tree/root/document/$i",title,"video/mp4",100L,0L,"old"))
            db.execSQL("INSERT INTO media_order VALUES(?,?)",arrayOf("id-$i",title))
        }
        db.execSQL("DELETE FROM search_schema")
        MediaLibrary(app,{db},{listOf(folder)},{false}).use {index->
            cases.forEach {(title,query)->
                assertTrue(MediaSearch.matches(title,query))
                assertEquals(listOf(title),index.search(query).entries.map {it.title})
            }
        }
    }

    @Test fun cjkSubstringSearchUsesTheIndexAndRejectsNoncontiguousGramMatches() {
        val db=database();val folder=DeviceFolder("content://device.files/tree/root","Root")
        val root=java.security.MessageDigest.getInstance("SHA-256").digest(folder.uri.toByteArray()).joinToString(""){"%02x".format(it)}
        MediaLibrary(app,{db},{listOf(folder)},{false}).use {index->
            listOf("千と千尋の神隠し","神隠〇隠し","流浪地球2","Episode 10").forEachIndexed {i,title->
                db.execSQL("INSERT INTO media VALUES(?,?,?,?,?,?,?,?)",arrayOf<Any>("id-$i",root,"content://device.files/tree/root/document/$i",title,"video/mp4",1L,0L,"test"))
            }
            assertEquals(listOf("千と千尋の神隠し"),index.search("神隠し").entries.map {it.title})
            assertEquals(listOf("流浪地球2"),index.search("地球2").entries.map {it.title})
            assertTrue(index.search("isode").entries.isEmpty())
        }
    }

}
