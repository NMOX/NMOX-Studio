package org.nmox.studio.ui.update;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/**
 * The list of modules an update centre offers, made again from the few things
 * the platform needs to know, with every address in it led through
 * {@link ReleaseUpdates}. The platform acts on a list as soon as it has read
 * it, and nobody has signed a list: it writes each licence into a file of the
 * licence's name wherever that name leads, fetches a licence it is given an
 * address for, and reads a manifest's names in capitals or not. So nothing is
 * looked for and taken out here. What is not in {@link #MAY_SAY} is not
 * handed on, and what a new release needs to say has to be added first.
 */
final class UpdateCatalog {

    private static final String MODULE = "module";
    private static final String MANIFEST = "manifest";
    private static final String LICENSE = "license";
    private static final String DISTRIBUTION = "distribution";

    /** Each element of a list, and the attributes it may have, spelled as they are here. */
    private static final Map<String, List<String>> MAY_SAY = Map.of(
            "module_updates", List.of("timestamp"),
            MODULE, List.of("codenamebase", DISTRIBUTION, "downloadsize", LICENSE, "needsrestart", "releasedate", "moduleauthor",
                    "targetcluster", "eager", "autoload", "preferredupdate"),
            MANIFEST, List.of("OpenIDE-Module", "OpenIDE-Module-Name", "OpenIDE-Module-Specification-Version",
                    "OpenIDE-Module-Implementation-Version", "OpenIDE-Module-Module-Dependencies", "OpenIDE-Module-Package-Dependencies",
                    "OpenIDE-Module-Java-Dependencies", "OpenIDE-Module-Short-Description", "OpenIDE-Module-Long-Description",
                    "OpenIDE-Module-Display-Category", "OpenIDE-Module-Provides", "OpenIDE-Module-Requires", "OpenIDE-Module-Recommends",
                    "OpenIDE-Module-Needs", "AutoUpdate-Show-In-Client", "AutoUpdate-Essential-Module"),
            "message_digest", List.of("algorithm", "value"),
            LICENSE, List.of("name"));

    /** These become the name of a file or a folder. */
    private static final Set<String> NAMES = Set.of("name", LICENSE, "targetcluster");
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,63}");

    private UpdateCatalog() {
    }

    /** @param from where the catalog was read, which an address relative to it starts at */
    static byte[] throughTheCheck(byte[] catalog, URI from) throws IOException {
        Element said = parse(catalog).getDocumentElement();
        Document list = parse("<module_updates/>".getBytes(StandardCharsets.UTF_8));
        Element all = list.getDocumentElement();
        if (!said.getTagName().equals(all.getTagName())) {
            throw new IOException("not a list of updates");
        }
        copy(said, all);
        for (Element module : within(said, MODULE)) {
            Element made = add(module, all);
            made.setAttribute(DISTRIBUTION, checked(module, from) + "#" + promise(module).fragment());
            add(within(module, MANIFEST).get(0), made);
            for (Element digest : within(module, "message_digest")) {
                add(digest, made);
            }
        }
        for (Element licence : within(said, LICENSE)) {
            add(licence, all).setTextContent(plain(licence.getTextContent()));
        }
        return write(list);
    }

    private static String checked(Element module, URI from) throws IOException {
        if (!module.hasAttribute(DISTRIBUTION)) {
            throw new IOException("the list of updates does not say where a module is");
        }
        URI address;
        try {
            address = from.resolve(module.getAttribute(DISTRIBUTION));
        } catch (IllegalArgumentException malformed) {
            throw new IOException("the list of updates holds an address that is none", malformed);
        }
        String plain = address.toString();
        int hash = plain.indexOf('#');
        URI checked = ReleaseUpdates.address(hash < 0 ? plain : plain.substring(0, hash));
        if (ReleaseUpdates.plainlyHere(checked) && !ReleaseUpdates.plainlyHere(from)) {
            // a list from elsewhere would have this machine call its own services
            throw new IOException("a list of updates from " + from.getHost() + " names an address on this machine");
        }
        return ReleaseUpdates.PROTOCOL + ":" + checked;
    }

    private static List<Element> within(Element parent, String name) {
        NodeList found = parent.getElementsByTagName(name);
        return IntStream.range(0, found.getLength()).mapToObj(i -> (Element) found.item(i)).toList();
    }

    private static Element add(Element said, Element parent) throws IOException {
        Element made = parent.getOwnerDocument().createElement(said.getTagName());
        parent.appendChild(made);
        copy(said, made);
        return made;
    }

    private static void copy(Element said, Element made) throws IOException {
        for (String attribute : MAY_SAY.get(made.getTagName())) {
            if (said.hasAttribute(attribute)) {
                String value = said.getAttribute(attribute);
                if (NAMES.contains(attribute) && !NAME.matcher(value).matches()) {
                    throw new IOException("the list of updates gives a " + attribute + " that is no name");
                }
                made.setAttribute(attribute, plain(value));
            }
        }
    }

    /** The Plugins window shows what a list says as HTML. */
    private static String plain(String text) {
        return text.replace('<', '\u2039');
    }

    /** What a {@code <module>} says it is, in the catalog and in the module file alike. */
    static Promise promise(Element module) throws IOException {
        NodeList manifests = module.getElementsByTagName(MANIFEST);
        if (!module.getTagName().equals(MODULE) || manifests.getLength() != 1) {
            throw new IOException("a module that does not say what it is");
        }
        Element manifest = (Element) manifests.item(0);
        String name = manifest.getAttribute("OpenIDE-Module");
        int major = name.indexOf('/');
        name = major < 0 ? name : name.substring(0, major);
        if (!name.equals(module.getAttribute("codenamebase"))) {
            throw new IOException("a module with two names");
        }
        try {
            return new Promise(name, manifest.getAttribute("OpenIDE-Module-Specification-Version"));
        } catch (IllegalArgumentException unsaid) {
            throw new IOException("a module that does not say what it is", unsaid);
        }
    }

    /** Reads it without fetching anything it names: a catalog and a module file each begin by naming a DTD on the web. */
    static Document parse(byte[] xml) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setXIncludeAware(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));
            builder.setErrorHandler(null);
            return builder.parse(new ByteArrayInputStream(xml));
        } catch (SAXException | ParserConfigurationException malformed) {
            throw new IOException("not the XML it should be", malformed);
        }
    }

    private static byte[] write(Document document) throws IOException {
        try {
            TransformerFactory factory = TransformerFactory.newDefaultInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
            Transformer transformer = factory.newTransformer();
            // the platform validates, and has this one with it; the list's own would be fetched
            transformer.setOutputProperty(OutputKeys.DOCTYPE_PUBLIC, "-//NetBeans//DTD Autoupdate Catalog 2.8//EN");
            transformer.setOutputProperty(OutputKeys.DOCTYPE_SYSTEM, "http://www.netbeans.org/dtds/autoupdate-catalog-2_8.dtd");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            transformer.transform(new DOMSource(document), new StreamResult(out));
            return out.toByteArray();
        } catch (TransformerException unwritable) {
            throw new IOException("the list of updates cannot be written out again", unwritable);
        }
    }
}
