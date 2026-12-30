package android.util

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlSerializer

/** The reader and writer are the ones Android has. */
object Xml {
    @JvmStatic fun newPullParser(): XmlPullParser = org.kxml2.io.KXmlParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true) }
    @JvmStatic fun newSerializer(): XmlSerializer = org.kxml2.io.KXmlSerializer()
}
