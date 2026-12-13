package story.runtime

import kotlinx.serialization.json.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import story.contracts.*
import story.domain.*
import story.agent.*
import kotlin.test.*

/** Explicit opt-in: only the original fictional fixture is sent to the selected loopback model. */
class LocalModelTest {
    @Test fun resolveAndNarrateAcrossTwoLocalPlayers() {
        val local=System.getenv("DEEPFANTASY_TEST_MODEL").orEmpty()
        assumeTrue(local.isNotBlank())
        val fixture=StoryTest()
        fixture.folder.create()
        try {
            fixture.init()
            try {
                fixture.close()
                val adapter=StoryModel(fixture.secrets::get)
                val traced=object:Model {
                    override fun call(profile:Profile,purpose:String,language:String,prompt:Prompt):Reply {
                        val start=System.nanoTime()
                        return try {
                            adapter.call(profile,purpose,language,prompt).also {println(purpose+" ("+(System.nanoTime()-start)/1_000_000+" ms) "+it.output.keys)}
                        } catch(t:Exception){println(purpose+" failed "+t.javaClass.simpleName+" "+t.message?.take(160));throw t}
                    }
                }
                fixture.e=Engine(fixture.folder.root,fixture.secrets,model=traced,now={fixture.time},random={0})
                val e=fixture.e
                e.db.run("UPDATE model_profile SET active=0")
                e.db.run("INSERT INTO model_profile VALUES('local-model','CUSTOM','READY',1,'CHAT','http://127.0.0.1:11434/v1',?,NULL,?,1,1)",local,obj("strictJson" to true,"contextTokens" to 8192,"maxOutputTokens" to 1400,"probeMs" to e.now()))
                fixture.setup()
                fixture.submit(fixture.a,"I ask the ferryman for the last berth on the boat.")
                fixture.submit(fixture.b,"I offer to pay for the only remaining berth and board the boat.")
                fixture.drain()
                val db=e.db
                val jobs=db.rows("SELECT purpose,state,attempt,error FROM model_job ORDER BY rowid")
                println("Model "+local+" "+jobs)
                println("Synthetic review results: "+db.rows("SELECT output_json FROM model_job WHERE purpose='REVIEW'"))
                println("Synthetic round phases: "+db.rows("SELECT phase,pause FROM room"))
                assertTrue(jobs.none {it.s("state")=="BLOCKED"},jobs.toString())
                assertTrue(db.rows("SELECT id FROM random_check").isNotEmpty(),"No conflict draw")
                assertEquals(2,e.db.rows("SELECT id FROM story_event").size)
                assertTrue(e.db.rows("SELECT job_id FROM model_usage_call WHERE state='SUCCEEDED' AND usage_source='REPORTED'").size>=5)
                assertEquals("COLLECTING",fixture.view(fixture.b).str("phase"))
            } finally {fixture.close()}
        } finally {fixture.folder.delete()}
    }
}
