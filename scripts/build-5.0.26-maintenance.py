"""Build 5.0.26 with offline learning and whole-video subtitles from original-signed 5.0.22."""
import importlib.util
import pathlib

if __name__ == '__main__':
    spec = importlib.util.spec_from_file_location('maintenance', pathlib.Path(__file__).with_name('build-5.0.16-maintenance.py'))
    builder = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(builder)
    builder.BASE_SHA = 'd608ae2cce053bf083b5f9d97fef546265ed358ff4540e70a9265937718db05b'
    builder.VERSION_NAME = '5.0.26'
    builder.VERSION_CODE = 85
    builder.BUILD_DIR = 'maintenance526'
    builder.ADDITIONAL_ROOTS = ('JourneyImmersionActivity', 'JourneyCaptionDraft', 'JourneyCaptionService')
    builder.NEW_ROOTS = ('JourneyBatchCaption', 'JourneyCaptionTranslation')
    builder.EXTRA_ASSETS = tuple('journey/course-audio/'+name for name in
        ['level'+str(i)+'.zip' for i in range(6)]+['index.json','NOTICE.txt','MODEL_CARD.txt'])
    builder.__doc__ = __doc__
    builder.main()
