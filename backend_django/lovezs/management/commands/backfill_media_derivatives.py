from django.core.management.base import BaseCommand

from lovezs.media_derivatives import HEIF_SUPPORTED, generate_image_derivatives, is_heif
from lovezs.models import Photo


class Command(BaseCommand):
    help = (
        'Generate missing compressed and thumbnail images for uploaded photos. '
        'With --force, regenerate even if the compressed_url is already set. '
        'HEIC/HEIF photos need pillow-heif to be installed.'
    )

    def add_arguments(self, parser):
        parser.add_argument(
            '--force',
            action='store_true',
            help='Regenerate derivatives even when the record already has a compressed_url.',
        )
        parser.add_argument(
            '--only-heic',
            action='store_true',
            help='Only process HEIC/HEIF photos.',
        )

    def handle(self, *args, **options):
        force = options['force']
        only_heic = options['only_heic']

        photos = Photo.objects.filter(mimetype__startswith='image/')
        if only_heic:
            photos = photos.filter(filename__iregex=r'\.(heic|heif|hif)$')

        total = photos.count()
        generated = 0
        skipped = 0
        heic_skipped = 0

        for photo in photos.iterator():
            if not force and photo.compressed_url:
                skipped += 1
                continue

            derivatives = generate_image_derivatives(photo.filename)
            if not derivatives:
                skipped += 1
                if is_heif(photo.filename) and not HEIF_SUPPORTED:
                    heic_skipped += 1
                self.stdout.write(self.style.WARNING(f'Skipped {photo.filename}'))
                continue

            if photo.compressed_url != derivatives.compressed_url:
                photo.compressed_url = derivatives.compressed_url
                photo.save(update_fields=['compressed_url'])
            generated += 1

        message = f'Processed {generated} image(s), skipped {skipped}, total {total}.'
        if heic_skipped:
            message += f' {heic_skipped} HEIC photo(s) skipped: pillow-heif is not installed.'
            self.stdout.write(self.style.ERROR('HEIC support missing — install pillow-heif.'))
        self.stdout.write(self.style.SUCCESS(message))
