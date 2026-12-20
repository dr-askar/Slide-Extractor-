package pro.slide

import android.content.Context
import androidx.room.*
import java.io.File
import kotlinx.coroutines.flow.Flow

@Entity
data class Project(
 @PrimaryKey val id:Long = System.currentTimeMillis(),
 val uri:String, val title:String, val duration:Long,
 val pos:Long=0, val state:String="Ready", val crop:String="",
 val ocr:Boolean=true, val collapse:Boolean=true, val auto:Boolean=true,
 val camera:Boolean=false, val language:String="eng+ara",
 @ColumnInfo(defaultValue="1.0") val speed:Float=1f,
 @ColumnInfo(defaultValue="''") val source:String="", val voice:String="off",
 @ColumnInfo(defaultValue="0") val audioOnly:Boolean=false,
 @ColumnInfo(defaultValue="0") val captions:Boolean=false,
 @ColumnInfo(defaultValue="''") val soundUri:String="",
 @ColumnInfo(defaultValue="0") val offsetMs:Long=0
)

@Entity(indices=[Index(value=["project","time"],unique=true)])
data class Slide(
 @PrimaryKey(autoGenerate=true) val id:Long=0,
 val project:Long, val time:Long, val rank:Long=time, val path:String,
 val text:String="", val boxes:String="[]", val quality:Int=100,
 val hidden:Boolean=false, val note:String="", val flag:String="", val crop:String="",
 val transcript:String="",val summary:String="",val spoken:Boolean=false,
 @ColumnInfo(defaultValue="0") val repeatOf:Long=0,
 @ColumnInfo(defaultValue="''") val draft:String="",
 @ColumnInfo(defaultValue="''") val sourceKey:String="",
 @ColumnInfo(defaultValue="''") val draftLanguage:String="",
 @ColumnInfo(defaultValue="0") val approved:Boolean=false
)

@Fts4(tokenizer=FtsOptions.TOKENIZER_UNICODE61)
@Entity
data class Words(@PrimaryKey @ColumnInfo(name="rowid") val id:Int,val body:String)

fun normalize(s:String)=s.lowercase().replace(Regex("[ً-ٟـ]"),"")
 .replace(Regex("[أإآ]"),"ا").replace('ى','ي')

@Entity(primaryKeys=["project","sequence"])
data class SpeechSlice(val project:Long,val sequence:Int,val startMs:Long,val endMs:Long,
 val raw:String,val overlap:Boolean,val profile:String,val detected:String)

internal const val speechSql="CREATE TABLE IF NOT EXISTS SpeechSlice (project INTEGER NOT NULL, sequence INTEGER NOT NULL, startMs INTEGER NOT NULL, endMs INTEGER NOT NULL, raw TEXT NOT NULL, overlap INTEGER NOT NULL, profile TEXT NOT NULL, detected TEXT NOT NULL, PRIMARY KEY(project,sequence))"

@Dao
abstract class Store {
 @Query("SELECT * FROM SpeechSlice WHERE project=:id ORDER BY sequence") abstract fun slices(id:Long):List<SpeechSlice>
 @Insert(onConflict=OnConflictStrategy.REPLACE) abstract fun checkpoint(slice:SpeechSlice)
 @Query("DELETE FROM SpeechSlice WHERE project=:id") abstract fun clearSpeech(id:Long)
 @Transaction open fun restartSpeech(p:Project){
    clearSpeech(p.id)
    writeBatch(timeline(p.id).map{it.copy(spoken=false)})
    save(p)
 }
 @Transaction open fun replaceCaptions(id:Long,items:List<Slide>){
    clearSpeech(id)
    writeBatch(items)
 }
 @Query("SELECT * FROM Project ORDER BY id DESC") abstract fun projects():Flow<List<Project>>
 @Query("SELECT * FROM Project WHERE id=:id") abstract fun project(id:Long):Project?
 @Insert(onConflict=OnConflictStrategy.REPLACE) abstract fun save(p:Project)
 @Query("SELECT * FROM Slide WHERE project=:id ORDER BY rank") abstract fun forExport(id:Long):List<Slide>
 @Query("SELECT * FROM Slide WHERE project=:id ORDER BY rank") abstract fun slides(id:Long):Flow<List<Slide>>
 @Query("SELECT * FROM Slide WHERE project=:id ORDER BY time DESC LIMIT 1") abstract fun last(id:Long):Slide?
 @Query("SELECT * FROM Slide WHERE project=:id AND (hidden=0 OR repeatOf>0) ORDER BY time") abstract fun timeline(id:Long):List<Slide>
 @Query("SELECT time FROM Slide WHERE project=:id AND hidden=1 AND flag='Build step' ORDER BY time") abstract fun buildTimes(id:Long):List<Long>
 @Query("SELECT count(*) FROM Slide WHERE project=:id AND quality<0 AND hidden=0") abstract fun pendingOcr(id:Long):Int
 @Query("SELECT * FROM Slide WHERE id=:id") abstract fun slide(id:Long):Slide?
 @Query("SELECT rowid FROM Words WHERE Words MATCH :q") abstract fun matches(q:String):List<Long>
 @Insert(onConflict=OnConflictStrategy.REPLACE) abstract fun put(s:Slide):Long
 @Insert(onConflict=OnConflictStrategy.REPLACE) abstract fun index(w:Words)
 @Query("DELETE FROM Words WHERE rowid IN (SELECT id FROM Slide WHERE project=:id)") abstract fun clearIndex(id:Long)
 @Query("DELETE FROM Slide WHERE project=:id") abstract fun clearSlides(id:Long)
 @Query("DELETE FROM Project WHERE id=:id") abstract fun remove(id:Long)
 @Transaction open fun clear(id:Long){ clearSpeech(id); clearIndex(id); clearSlides(id) }
 @Transaction open fun write(s:Slide):Slide {
   val old=if(s.id>0)slide(s.id)else null
   val changed=old!=null && (old.text!=s.text || old.transcript!=s.transcript || old.repeatOf!=s.repeatOf)
   val fresh=if(changed)s.copy(approved=false)else s
   val id=put(fresh)
   index(Words(id.toInt(),normalize(s.text+" "+s.note+" "+s.transcript+" "+if(fresh.approved)fresh.draft else "")))
   if(changed && old!=null && old.repeatOf!=0L)slide(old.repeatOf)?.let{
      if(it.approved)write(it.copy(approved=false))
   }
   return fresh.copy(id=id)
 }
 // The speech pass can finish during a request. Compare the current source
 // and draft inside the same transaction that writes the reply.
 @Transaction open fun commitDraft(raw:Slide,source:Slide,body:String,language:String):Boolean{
    val now=slide(raw.id)?:return false
    val merged=if(raw.transcript!=source.transcript && source.spoken && !raw.spoken && !raw.hidden &&
        raw.transcript.isBlank() && source.repeatOf==0L && raw.draft.isBlank() && now==raw &&
        !hasRepeat(raw.id)) {
        // A completed interval can be saved before the speech pass finishes.
        // Leave spoken=false until final alignment, so pause can reuse the slices.
        now.copy(transcript=source.transcript,summary=source.summary)
    }else now
    if(now.hidden || now.approved || now.draft!=raw.draft || now.sourceKey!=raw.sourceKey ||
        now.text!=raw.text || now.project!=raw.project || now.time!=raw.time)return false
    val live=if(hasRepeat(raw.id))merged.withRepeats(timeline(now.project)) else merged
    if(live.sourceId()!=source.sourceId())return false
    write(merged.copy(draft=body,draftLanguage=language,sourceKey=source.sourceId(),approved=false))
    return true
 }
 @Query("SELECT EXISTS(SELECT 1 FROM Slide WHERE repeatOf=:owner AND hidden=1)") abstract fun hasRepeat(owner:Long):Boolean
 @Transaction open fun finishSpeech(items:List<Slide>){
    for(item in items){
        val current=slide(item.id)?:continue
        write(current.copy(transcript=item.transcript,summary=item.summary,spoken=item.spoken))
    }
 }
 @Transaction open fun commit(p:Project,s:Slide, prior:Slide?):Slide {
   if(prior!=null) write(prior)
   val result=write(s)
   save(p)
   return result
 }
 @Transaction open fun applyReview(id:Long,before:List<Slide>,after:List<Slide>){
    require(before.size==after.size && forExport(id)==before)
    for((i,s) in after.withIndex()){
        if(before[i]==s)continue
        val old=before[i]
        require(s.project==id && !old.approved && old.note.isBlank())
        require(s.copy(hidden=old.hidden,repeatOf=old.repeatOf,flag=old.flag)==old)
        require((s.reviewRepeat() && (!old.hidden || old.reviewRepeat())) ||
            (s.meetingInterval() && !old.hidden && !s.hidden))
        put(s)
    }
 }
 @Transaction open fun undoReview(id:Long){
    for(s in forExport(id)){
       if(s.reviewRepeat())put(s.copy(hidden=false,repeatOf=0L,flag=s.flag.removePrefix(REVIEW_REPEAT)))
       else if(s.meetingInterval())put(s.copy(flag=s.flag.removePrefix(BREAK_FLAG)))
    }
 }
 @Transaction open fun writeBatch(items:List<Slide>){
    items.forEach{write(it)}
 }
 @Transaction open fun saveDiscussion(cards:List<Slide>,repeats:List<Slide>){
    val saved=cards.map{write(it)}
    // Keep every hidden frame recoverable. A new discussion interval owns
    // later repeats so their speech cannot leak into an earlier slide.
    for(s in repeats){
       val owner=saved.lastOrNull{it.time<s.time}?:continue
       write(s.copy(repeatOf=owner.id,flag="Repeat · "+stamp(owner.time)))
    }
 }
 @Transaction open fun swap(a:Slide,b:Slide){
   put(a.copy(rank=b.rank)); put(b.copy(rank=a.rank))
 }
}

@Database(entities=[Project::class,Slide::class,Words::class,SpeechSlice::class],version=7,exportSchema=false)
abstract class Library:RoomDatabase(){
 abstract fun store():Store
 companion object {
  @Volatile private var instance:Library?=null
  fun of(c:Context):Store = (instance ?: synchronized(this){
    instance ?: Room.databaseBuilder(c.applicationContext,Library::class.java,
       File(c.noBackupFilesDir,"projects.db").absolutePath).addMigrations(object:androidx.room.migration.Migration(1,2){
        override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){
           db.execSQL("ALTER TABLE Project ADD COLUMN speed REAL NOT NULL DEFAULT 1.0")
           db.execSQL("ALTER TABLE Project ADD COLUMN source TEXT NOT NULL DEFAULT ''")
        }
       },object:androidx.room.migration.Migration(2,3){
        override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){
           db.execSQL("ALTER TABLE Project ADD COLUMN voice TEXT NOT NULL DEFAULT 'off'")
           db.execSQL("ALTER TABLE Slide ADD COLUMN transcript TEXT NOT NULL DEFAULT ''")
           db.execSQL("ALTER TABLE Slide ADD COLUMN summary TEXT NOT NULL DEFAULT ''")
           db.execSQL("ALTER TABLE Slide ADD COLUMN spoken INTEGER NOT NULL DEFAULT 0")
        }
       },object:androidx.room.migration.Migration(3,4){
        override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){
           db.execSQL("ALTER TABLE Project ADD COLUMN audioOnly INTEGER NOT NULL DEFAULT 0")
           db.execSQL("ALTER TABLE Slide ADD COLUMN repeatOf INTEGER NOT NULL DEFAULT 0")
        }
       },object:androidx.room.migration.Migration(4,5){
        override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){
           db.execSQL("ALTER TABLE Project ADD COLUMN captions INTEGER NOT NULL DEFAULT 0")
           db.execSQL("ALTER TABLE Project ADD COLUMN soundUri TEXT NOT NULL DEFAULT ''")
           db.execSQL("ALTER TABLE Project ADD COLUMN offsetMs INTEGER NOT NULL DEFAULT 0")
        }
       },object:androidx.room.migration.Migration(5,6){
        override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){
           db.execSQL("ALTER TABLE Slide ADD COLUMN draft TEXT NOT NULL DEFAULT ''")
           db.execSQL("ALTER TABLE Slide ADD COLUMN sourceKey TEXT NOT NULL DEFAULT ''")
           db.execSQL("ALTER TABLE Slide ADD COLUMN draftLanguage TEXT NOT NULL DEFAULT ''")
           db.execSQL("ALTER TABLE Slide ADD COLUMN approved INTEGER NOT NULL DEFAULT 0")
        }
       },object:androidx.room.migration.Migration(6,7){
        override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){db.execSQL(speechSql)}
       }).build().also{instance=it}
  }).store()
 }
}
fun Context.folder(id:Long)=File(noBackupFilesDir,"slides/$id").apply{mkdirs()}
fun stamp(ms:Long)="%02d:%02d:%02d".format(java.util.Locale.US,ms/3600000,ms/60000%60,ms/1000%60)

