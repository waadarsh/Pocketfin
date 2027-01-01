package dev.waadarsh.pocketfin;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

/**
 * Jellyfin's network.xml. The app writes it once; after that it belongs to the user, and only the
 * settings that would cut the app off from its own server at http://127.0.0.1:8096 are put back.
 */
final class JellyfinNetworkConfig {

    private static final String LOOPBACK = "127.0.0.1";

    static final String DEFAULT_XML = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
            + "<NetworkConfiguration xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xmlns:xsd=\"http://www.w3.org/2001/XMLSchema\">\n"
            + "  <RequireHttps>false</RequireHttps>\n"
            + "  <InternalHttpPort>8096</InternalHttpPort>\n"
            + "  <InternalHttpsPort>8920</InternalHttpsPort>\n"
            + "  <PublicHttpPort>8096</PublicHttpPort>\n"
            + "  <PublicHttpsPort>8920</PublicHttpsPort>\n"
            + "  <AutoRunWebApp>false</AutoRunWebApp>\n"
            + "  <EnableRemoteAccess>true</EnableRemoteAccess>\n"
            + "  <LocalNetworkAddresses />\n"
            + "  <LocalNetworkSubnets />\n"
            + "  <KnownProxies />\n"
            + "  <IgnoreVirtualInterfaces>false</IgnoreVirtualInterfaces>\n"
            + "  <VirtualInterfaceNames />\n"
            + "  <EnablePublishedServerUriByRequest>true</EnablePublishedServerUriByRequest>\n"
            + "</NetworkConfiguration>";

    private JellyfinNetworkConfig() {}

    /**
     * What to write over the existing file, or null to leave it alone. A missing or unreadable file
     * gets the defaults.
     */
    static String updated(byte[] existing) {
        if (existing == null || existing.length == 0) return DEFAULT_XML;
        try {
            Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(new ByteArrayInputStream(existing));
            Element root = document.getDocumentElement();
            if (!"NetworkConfiguration".equals(root.getTagName())) return DEFAULT_XML;

            // An absent element already has the value needed here: it is Jellyfin's own default
            boolean changed = set(root, "InternalHttpPort", "8096");
            changed |= set(root, "RequireHttps", "false");
            changed |= set(root, "EnableIPv4", "true");
            // The app asks for its pages at the root
            changed |= set(root, "BaseUrl", "");
            changed |= keepLoopback(document, root);
            if (!changed) return null;

            Transformer transformer = TransformerFactory.newInstance().newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, StandardCharsets.UTF_8.name());
            StringWriter out = new StringWriter();
            transformer.transform(new DOMSource(document), new StreamResult(out));
            return out.toString();
        } catch (Exception e) {
            return DEFAULT_XML;
        }
    }

    private static Element child(Element parent, String name) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element && name.equals(((Element) node).getTagName())) return (Element) node;
        }
        return null;
    }

    private static boolean set(Element root, String name, String value) {
        Element element = child(root, name);
        if (element == null || value.equalsIgnoreCase(element.getTextContent().trim())) return false;
        element.setTextContent(value);
        return true;
    }

    /** A list of addresses to listen on leaves out 127.0.0.1 unless it names it. */
    private static boolean keepLoopback(Document document, Element root) {
        Element list = child(root, "LocalNetworkAddresses");
        if (list == null) return false;
        boolean restricted = false;
        for (Node node = list.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element)) continue;
            String address = node.getTextContent().trim();
            if (LOOPBACK.equals(address)) return false;
            restricted |= !address.isEmpty();
        }
        if (!restricted) return false;
        Element loopback = document.createElement("string");
        loopback.setTextContent(LOOPBACK);
        list.appendChild(loopback);
        return true;
    }
}
