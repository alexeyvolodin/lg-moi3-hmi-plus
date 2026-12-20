"""Exercise the locale reader with the pinned GUI configuration API."""
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ONCAR = Path(__file__).resolve().parents[1]
TOOLS = ONCAR.parent
sys.path.insert(0, str(ONCAR))
from i18n_tools import ROOT, translations

MODULES = {
    'tile-runtime': TOOLS / 'hmi-local/overlay/performance',
    'sportmonitor': TOOLS / 'hmi-performance-monitor',
    'offroadmonitor': TOOLS / 'hmi-offroad-monitor',
    'ambient-rgb': TOOLS / 'hmi-ambient-rgb',
    'lifecycle-sound': TOOLS / 'hmi-sound',
}

DUMP = Path(os.environ.get('MOI3_DUMP', 'C:/Cupra Dump' if os.name == 'nt' else '/mnt/c/Cupra Dump'))
JARS = [DUMP / item for item in ('vw/hmi/jar/MIBHMI-STD-H42.325.153-bin.jar',
                                'lge/hmi/jar/MIBHMI-DSI.jar', 'vw/hmi/lib/osgi.jar')]

PROOF = """import com.lge.mib3oi.dsi.base.ServiceManager;
import de.vw.mib.configuration.ConfigurationManager;
import de.vw.mib.configuration.NvListener;
import java.lang.reflect.Proxy;
import moi3.i18n.HmiLanguage;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;

public final class LanguageProof {
    private static String selected = "NO_LANGUAGE";
    private static NvListener listener;
    private static int subscriptions;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void select(String language) {
        selected = language;
        listener.notifyNvListener(NvListener.NV_CURRENT_GUI_LANGUAGE);
    }

    private static void text(String module, String key, String expected) {
        String actual = HmiLanguage.text(module, key);
        check(expected.equals(actual), module + " " + key + ": " + actual);
    }

    public static void main(String[] args) {
        boolean custom = args.length != 0;
        HmiLanguage.tick();
        text("tile-runtime", "settings.display", "Display & tiles");

        ConfigurationManager config = (ConfigurationManager) Proxy.newProxyInstance(
                LanguageProof.class.getClassLoader(), new Class<?>[]{ConfigurationManager.class}, (proxy, method, values) -> {
                    if (method.getName().equals("getCurrentGuiLanguage")) return selected;
                    if (method.getName().equals("addNvListener")) {
                        check(((Integer) values[1]) == NvListener.NV_CURRENT_GUI_LANGUAGE, "wrong language event");
                        listener = (NvListener) values[0];
                        subscriptions++;
                    }
                    return null;
                });
        ServiceReference reference = (ServiceReference) Proxy.newProxyInstance(
                LanguageProof.class.getClassLoader(), new Class<?>[]{ServiceReference.class}, (p, m, a) -> null);
        ServiceManager.bundleContext = (BundleContext) Proxy.newProxyInstance(
                LanguageProof.class.getClassLoader(), new Class<?>[]{BundleContext.class}, (proxy, method, values) -> {
                    if (method.getName().equals("getServiceReference")) return reference;
                    if (method.getName().equals("getService")) return config;
                    return null;
                });

        selected = "nl_NL";
        HmiLanguage.tick();
        HmiLanguage.tick();
        check(subscriptions == 1, "subscribe once");
        text("tile-runtime", "settings.display", custom ? "Mijn Nederlandse scherm" : "Scherm en tegels");
        text("tile-runtime", "settings.maps", custom ? "Mijn kaarten" : "Navigatie en kaarten");
        text("tile-runtime", "settings.vehicle", "Voertuigvoorkeuren");
        text("sportmonitor", "menu", "Prestaties");
        text("lifecycle-sound", "welcome", "Welkomstgeluid");
        text("ambient-rgb", "custom", "Eigen");

        long revision = HmiLanguage.revision();
        select("nl-NL");
        check(HmiLanguage.revision() == revision, "equivalent tags must not refresh");
        select("de_DE");
        check(HmiLanguage.revision() > revision, "factory event must invalidate cached text");
        text("tile-runtime", "tile.page.coolant", "Kühlmitteltemperatur");

        select("es_MX");
        text("offroadmonitor", "instrument.compass", "Brújula");
        text("language-proof", "region", custom ? "región de México" : "regional");
        text("language-proof", "base", "español");
        text("language-proof", "fallback", custom ? "My English" : "English");
        check("Preferencia: HMI+".equals(HmiLanguage.format("language-proof", "pattern", "HMI+")), "UTF-8 format");

        select("pl_PL");
        text("tile-runtime", "tile.page.analogClock", "Zegar analogowy");
        text("tile-runtime", "credits.polish", "Fistacho · Tłumaczenie polskie");
        text("ambient-rgb", "custom", "Własny");
        select("pt_PT");
        text("tile-runtime", "tile.page.analogClock", "Relógio analógico");
        text("tile-runtime", "credits.portuguese", "pedrocampota · Tradução portuguesa");
        text("sportmonitor", "menu", "Desempenho");
        select("pt_BR");
        text("tile-runtime", "tile.page.analogClock", "Relógio analógico");

        select("fr_FR");
        text("tile-runtime", "settings.display", custom ? "Mon écran et mes tuiles" : "Affichage et tuiles");
        text("tile-runtime", "settings.vehicle", "Préférences du véhicule");
        select("ro_RO");
        text("tile-runtime", "settings.display", "Afișaj și dale");
        text("tile-runtime", "tile.page.shortConsumptionPrimary", "Carburant · termen scurt");
        text("tile-runtime", "tile.page.shortConsumptionSecondary", "Baterie · termen scurt");
        text("tile-runtime", "tile.page.longConsumptionPrimary", "Carburant · termen lung");
        text("tile-runtime", "tile.page.longConsumptionSecondary", "Baterie · termen lung");
        text("tile-runtime", "tiles.powerUnit.horsepower", "Cai putere (hp)");
        text("sportmonitor", "menu", "Performanță");
        select("hr-HR");
        text("tile-runtime", "settings.display", "Zaslon i pločice");
        text("tile-runtime", "tile.page.shortConsumptionPrimary", "Gorivo · kratkoročno");
        text("tile-runtime", "tile.page.shortConsumptionSecondary", "Baterija · kratkoročno");
        text("tile-runtime", "tile.page.longConsumptionPrimary", "Gorivo · dugoročno");
        text("tile-runtime", "tile.page.longConsumptionSecondary", "Baterija · dugoročno");
        text("tile-runtime", "tiles.powerUnit.horsepower", "Konjska snaga (hp)");
        text("offroadmonitor", "instrument.compass", "Kompas");
        check("42%\\nProvjera".equals(HmiLanguage.format("tile-runtime", "updates.progress", "42", "Provjera")),
                "localized progress format");
        select("sv_SE");
        text("tile-runtime", "settings.vehicle", "Vehicle preferences");
        text("language-proof", "fallback", custom ? "My English" : "English");
        select("NO_LANGUAGE");
        text("tile-runtime", "settings.maps", "Navigation & maps");
        select("en_GB");
        text("tile-runtime", "settings.vehicle", "Vehicle preferences");
    }
}
"""


class LanguageTest(unittest.TestCase):
    def test_release_translation_keys_and_placeholders(self):
        for module, directory in MODULES.items():
            with self.subTest(module=module):
                resources = translations(directory, module)
                for tag in ('de', 'en', 'es', 'fr', 'hr', 'it', 'nl', 'pl', 'pt', 'ro'):
                    self.assertIn(f'moi3/{module}/i18n/{tag}.properties', resources)

    @unittest.skipUnless(shutil.which('javac') and shutil.which('java') and all(jar.is_file() for jar in JARS),
                         'JDK and pinned HMI dump required')
    def test_factory_switch_and_per_key_fallback(self):
        with tempfile.TemporaryDirectory() as temp:
            classes = Path(temp)
            proof = classes / 'LanguageProof.java'
            proof.write_text(PROOF, encoding='utf-8')
            fixture = classes / 'moi3/language-proof/i18n'
            fixture.mkdir(parents=True)
            for name, contents in {
                'en': 'fallback=English\npattern=Preference: {0}\nregion=generic\n',
                'es': 'base=español\npattern=Preferencia: {0}\n',
                'es-MX': 'region=regional\n',
            }.items():
                (fixture / (name + '.properties')).write_text(contents, encoding='utf-8')
            classpath = os.pathsep.join(map(str, JARS))
            sources = sorted((ROOT / 'src').rglob('*.java'))
            subprocess.run(['javac', '--release', '8', '-encoding', 'UTF-8', '-cp', classpath, '-d', temp,
                            *map(str, sources), str(proof)], check=True)
            classpath = os.pathsep.join([temp, classpath, *(str(path / 'resources') for path in MODULES.values())])
            subprocess.run(['java', '-Xverify:all', '-cp', classpath, 'LanguageProof'], check=True)
            user = classes / 'tmp/hmi-plus-translations'
            (user / 'tile-runtime').mkdir(parents=True)
            (user / 'language-proof').mkdir()
            overrides = {
                'tile-runtime/nl.properties': 'settings.display=Mijn scherm\nsettings.maps=Mijn kaarten\n',
                'tile-runtime/nl-NL.properties': '\ufeffsettings.display=Mijn Nederlandse scherm\nsettings.vehicle=\n',
                'tile-runtime/fr.properties': 'settings.display=Mon écran et mes tuiles\n',
                'language-proof/es-MX.properties': "region=región de México\npattern='{0}'\n",
                'language-proof/en.properties': 'fallback=My English\n',
            }
            for name, contents in overrides.items():
                (user / name).write_text(contents, encoding='utf-8')
            (user / 'tile-runtime/de-DE.properties').write_bytes(b'tile.page.coolant=\xff\n')
            subprocess.run(['java', '-Xverify:all', '-Dmoi3.local.root=' + temp,
                            '-cp', classpath, 'LanguageProof', 'custom'], check=True)


if __name__ == '__main__':
    unittest.main()
