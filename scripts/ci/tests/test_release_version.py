import tempfile
import unittest
import zipfile
from pathlib import Path

from release_fixture import release


class ReleaseVersionTest(unittest.TestCase):
    def test_pom_jar_and_tag_agree(self):
        with tempfile.TemporaryDirectory() as folder:
            pom = Path(folder) / 'pom.xml'
            pom.write_text('<project><version>1.2.3</version></project>')
            jar = Path(folder) / 'app.jar'
            for version in ('1.2.3', '0.0.1-SNAPSHOT'):
                with zipfile.ZipFile(jar, 'w') as archive:
                    archive.writestr('META-INF/MANIFEST.MF', 'Implementation-Version: ' + version)
                if version == '1.2.3':
                    self.assertEqual(release.check_version(jar, 'v1.2.3', pom), version)
                    with self.assertRaises(ValueError):
                        release.check_version(jar, 'v1.2.4', pom)
                else:
                    with self.assertRaises(ValueError):
                        release.check_version(jar, 'v1.2.3', pom)
