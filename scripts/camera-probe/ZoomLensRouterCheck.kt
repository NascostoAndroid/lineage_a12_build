import org.lineageos.aperture.models.CameraZoomGroup
import kotlin.math.abs
fun main() {
 val group = CameraZoomGroup(listOf(
  CameraZoomGroup.Lens("0",1f,1f,4f), CameraZoomGroup.Lens("50",0.5f,1f,4f)))
 fun route(value: Float, id: String, local: Float) {
  val actual=checkNotNull(group.route(value)); check(actual.cameraId==id && abs(actual.localZoom-local)<0.0001f) { "$value -> $actual" }
 }
 route(0.5f,"50",1f); route(0.75f,"50",1.5f); route(0.999f,"50",1.998f)
 route(1f,"0",1f); route(2f,"0",2f); route(8f,"0",4f); route(0.2f,"50",1f)
 val locked=checkNotNull(group.route(0.5f,"0")); check(locked.cameraId=="0" && locked.globalZoom==1f)
 val lockedUltra=checkNotNull(group.route(4f,"50")); check(lockedUltra.cameraId=="50" && lockedUltra.globalZoom==2f)
 for (value in listOf(0.5f,0.6f,0.75f,1f,2f,4f)) {
  check(abs(group.fromLinear(group.toLinear(value))-value)<0.0001f)
 }
 check(group.route(Float.NaN)==null); check(group.route(Float.POSITIVE_INFINITY)==null)
 check(group.route(1f,"unknown")==null)
 println("PASS: lens routing, threshold, clamping, recording lock and field-of-view slider")
}
