package vad.dashing.tbox

import android.view.View
import android.widget.FrameLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import vad.dashing.tbox.ui.MyLifecycleOwner

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ScreensaverOverlayLifecycleOwnerTest {

    @Test
    fun childOwnersAreInvisibleFromWindowRoot() {
        val context = RuntimeEnvironment.getApplication()
        val host = FrameLayout(context)
        val child = View(context)
        host.addView(child)
        val owner = resumedOwner()

        bindScreensaverOverlayTreeOwners(child, owner)

        assertSame(owner, child.findViewTreeLifecycleOwner())
        assertNull(host.findViewTreeLifecycleOwner())
        assertNull(host.findViewTreeSavedStateRegistryOwner())
        assertNull(host.findViewTreeViewModelStoreOwner())
    }

    @Test
    fun hostOwnersAreVisibleFromWindowRootAndChild() {
        val context = RuntimeEnvironment.getApplication()
        val host = FrameLayout(context)
        val child = View(context)
        val owner = resumedOwner()

        bindScreensaverOverlayTreeOwners(child, owner)
        bindScreensaverOverlayTreeOwners(host, owner)
        host.addView(child)

        assertSame(owner, host.findViewTreeLifecycleOwner())
        assertSame(owner, host.findViewTreeSavedStateRegistryOwner())
        assertSame(owner, host.findViewTreeViewModelStoreOwner())
        assertSame(owner, child.findViewTreeLifecycleOwner())
        assertSame(owner, child.findViewTreeSavedStateRegistryOwner())
        assertSame(owner, child.findViewTreeViewModelStoreOwner())
    }

    private fun resumedOwner(): MyLifecycleOwner =
        MyLifecycleOwner().also {
            it.setCurrentState(Lifecycle.State.CREATED)
            it.setCurrentState(Lifecycle.State.STARTED)
            it.setCurrentState(Lifecycle.State.RESUMED)
        }
}
