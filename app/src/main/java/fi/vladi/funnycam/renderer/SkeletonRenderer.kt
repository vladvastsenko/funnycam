package fi.vladi.funnycam.renderer

import android.content.Context
import android.os.SystemClock
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Utils
import fi.vladi.funnycam.animation.PoseSmoother
import fi.vladi.funnycam.animation.SkeletonRig
import fi.vladi.funnycam.tracking.PoseFrame
import java.nio.ByteBuffer

/** All Filament calls are on the Activity main thread. Camera pixels remain in PreviewView. */
class SkeletonRenderer(context: Context, texture: TextureView, private val onRender:()->Unit = {}): AutoCloseable {
    init { Utils.init() }
    private val engine=Engine.create()
    private val renderer=engine.createRenderer()
    private val scene=engine.createScene()
    private val view=engine.createView()
    private val cameraEntity=EntityManager.get().create()
    private val camera=engine.createCamera(cameraEntity)
    private val materials=UbershaderProvider(engine)
    private val loader=AssetLoader(engine,materials,EntityManager.get())
    private val resources=ResourceLoader(engine,true)
    private val helper=UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val modelBytes=context.assets.open("characters/skeleton.glb").use{it.readBytes()}
    private val asset=checkNotNull(loader.createAsset(ByteBuffer.allocateDirect(modelBytes.size).apply { put(modelBytes); flip() })){"Invalid skeleton GLB"}
    private val transforms=engine.transformManager
    private val nodes=SkeletonRig.names.associateWith { name ->
        val entity=asset.getFirstEntityByName(name)
        check(entity!=0){"Missing skeleton node: "+name}
        transforms.getInstance(entity).also{check(it!=0)}
    }
    private val smoother=PoseSmoother()
    private var latest:PoseFrame?=null
    private var swapChain:SwapChain?=null
    private var width=0
    private var height=0
    private var active=false
    private var enabled=true
    private var closed=false
    private var lastRender=0L
    private var dirty=true
    private var shown=false
    var minRenderIntervalNs=32_000_000L
    private val hidden=floatArrayOf(.00001f,0f,0f,0f,0f,.00001f,0f,0f,0f,0f,.00001f,0f,100f,100f,0f,1f)
    private val choreographer=Choreographer.getInstance()
    private val callback=object:Choreographer.FrameCallback {
        override fun doFrame(time:Long){
            if(!active||closed)return
            choreographer.postFrameCallback(this)
            if(time-lastRender<minRenderIntervalNs)return
            lastRender=time
            draw(time)
        }
    }

    init {
        resources.loadResources(asset)
        asset.releaseSourceData()
        scene.addEntities(asset.entities)
        view.setScene(scene)
        view.setCamera(camera)
        view.setBlendMode(View.BlendMode.TRANSLUCENT)
        view.setPostProcessingEnabled(false)
        renderer.setClearOptions(renderer.getClearOptions().apply{
            clear=true
            clearColor=floatArrayOf(0f,0f,0f,0f)
        })
        camera.lookAt(0.0,0.0,10.0,0.0,0.0,0.0,0.0,1.0,0.0)
        nodes.values.forEach{transforms.setTransform(it,hidden)}
        helper.setOpaque(false)
        helper.setRenderCallback(object:UiHelper.RendererCallback{
            override fun onNativeWindowChanged(surface:Surface){
                swapChain?.let{engine.destroySwapChain(it)}
                swapChain=engine.createSwapChain(surface,helper.swapChainFlags)
                dirty=true
            }
            override fun onDetachedFromSurface(){
                swapChain?.let{engine.destroySwapChain(it)}
                swapChain=null
                engine.flushAndWait()
            }
            override fun onResized(w:Int,h:Int){
                width=w;height=h;dirty=true
                if(w>0&&h>0){
                    view.setViewport(Viewport(0,0,w,h))
                    val aspect=w.toDouble()/h
                    camera.setProjection(Camera.Projection.ORTHO,-aspect,aspect,-1.0,1.0,.1,30.0)
                }
            }
        })
        helper.attachTo(texture)
    }

    fun submit(frame:PoseFrame?){
        if(closed)return
        dirty=true
        if(frame==null){smoother.reset();latest=null}
        else latest=smoother.filter(frame)
    }
    fun setEnabled(value:Boolean){enabled=value;dirty=true}
    fun start(){if(!active&&!closed){active=true;choreographer.postFrameCallback(callback)}}
    fun stop(){active=false;choreographer.removeFrameCallback(callback);submit(null)}
    private fun draw(time:Long){
        val chain=swapChain?:return
        if(!helper.isReadyToRender||width<=0||height<=0)return
        val f=latest?.takeIf{enabled&&SystemClock.uptimeMillis()-it.timestampMs<=300L}
        val visible=f!=null && f.joints.isNotEmpty()
        if(!dirty && visible==shown)return
        val pose=f?.let{SkeletonRig.transforms(it,width,height)}?:emptyMap()
        for((name,instance) in nodes)transforms.setTransform(instance,pose[name]?:hidden)
        if(renderer.beginFrame(chain,time)){
            renderer.render(view)
            renderer.endFrame()
            dirty=false;shown=visible;onRender()
        }
    }
    override fun close(){
        if(closed)return
        stop();closed=true
        helper.detach()
        scene.removeEntities(asset.entities)
        loader.destroyAsset(asset)
        resources.destroy()
        loader.destroy()
        materials.destroyMaterials()
        materials.destroy()
        view.setScene(null);view.setCamera(null)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyRenderer(renderer)
        engine.destroyCameraComponent(cameraEntity)
        EntityManager.get().destroy(cameraEntity)
        engine.destroy()
    }
}
