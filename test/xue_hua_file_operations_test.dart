import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:plugin_platform_interface/plugin_platform_interface.dart';
import 'package:xue_hua_file_operations/xue_hua_file_operations.dart';
import 'package:xue_hua_file_operations/xue_hua_file_operations_method_channel.dart';
import 'package:xue_hua_file_operations/xue_hua_file_operations_platform_interface.dart';

class MockXueHuaFileOperationsPlatform
    with MockPlatformInterfaceMixin
    implements XueHuaFileOperationsPlatform {
  Map<String, Object?>? lastCapture;
  MediaPickerOptions? lastMediaPickerOptions;

  @override
  Future<PlatformFile?> pickFile({
    bool withData = false,
    String? dialogTitle,
    FileType type = FileType.any,
    List<String>? allowedExtensions,
    List<String>? allowedMimeTypes,
    MediaPickerOptions? mediaPickerOptions,
  }) async {
    lastMediaPickerOptions = mediaPickerOptions;
    return PlatformFile(
      name: 'a.txt',
      size: 3,
      path: '/tmp/a.txt',
      bytes: withData ? Uint8List.fromList([1, 2, 3]) : null,
      identifier: 'file:///tmp/a.txt',
    );
  }

  @override
  Future<List<PlatformFile>?> pickFiles({
    int? maxFiles,
    bool withData = false,
    String? dialogTitle,
    FileType type = FileType.any,
    List<String>? allowedExtensions,
    List<String>? allowedMimeTypes,
    MediaPickerOptions? mediaPickerOptions,
  }) async {
    lastMediaPickerOptions = mediaPickerOptions;
    return [
      const PlatformFile(name: 'a.txt', size: 1, path: '/tmp/a.txt'),
      const PlatformFile(name: 'b.txt', size: 1, path: '/tmp/b.txt'),
    ];
  }

  @override
  Future<PlatformFile?> capturePhoto({
    CameraFacing preferredCamera = CameraFacing.rear,
    double? maxWidth,
    double? maxHeight,
    int? imageQuality,
    bool withData = false,
  }) async {
    lastCapture = {
      'preferredCamera': preferredCamera,
      'maxWidth': maxWidth,
      'maxHeight': maxHeight,
      'imageQuality': imageQuality,
    };
    return const PlatformFile(
      name: 'photo.jpg',
      size: 10,
      path: '/tmp/photo.jpg',
    );
  }

  @override
  Future<PlatformFile?> captureVideo({
    CameraFacing preferredCamera = CameraFacing.rear,
    Duration? maxDuration,
    bool withData = false,
  }) async {
    lastCapture = {
      'preferredCamera': preferredCamera,
      'maxDuration': maxDuration,
    };
    return const PlatformFile(
      name: 'clip.mp4',
      size: 20,
      path: '/tmp/clip.mp4',
    );
  }

  @override
  Future<LostCaptureResult> retrieveLostCapture() async =>
      LostCaptureResult.empty;

  @override
  Future<DirectoryResult?> pickDirectory({String? dialogTitle}) async {
    return const DirectoryResult(path: '/tmp', name: 'tmp');
  }

  @override
  Future<SaveFileResult?> saveFile({
    required String fileName,
    Uint8List? bytes,
    String? sourcePath,
    List<String>? allowedExtensions,
    String? dialogTitle,
  }) async {
    return SaveFileResult(name: fileName, path: '/tmp/$fileName');
  }

  @override
  Future<SaveToGalleryResult> saveToGallery({
    required String fileName,
    Uint8List? bytes,
    String? sourcePath,
    required GalleryMediaType type,
    String? albumName,
  }) async {
    return SaveToGalleryResult(
      name: fileName,
      path: '/tmp/$fileName',
      identifier: 'file:///tmp/$fileName',
    );
  }

  @override
  Future<void> openFile({String? path, String? identifier}) async {}

  @override
  Future<void> openAppSettings() async {}

  @override
  Future<GalleryPermissionStatus> galleryPermissionStatus({
    bool forAlbum = false,
  }) async {
    return GalleryPermissionStatus.granted;
  }

  @override
  Future<GalleryPermissionStatus> requestGalleryPermission({
    bool forAlbum = false,
  }) async {
    return forAlbum
        ? GalleryPermissionStatus.granted
        : GalleryPermissionStatus.limited;
  }
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  final XueHuaFileOperationsPlatform initialPlatform =
      XueHuaFileOperationsPlatform.instance;

  test('$MethodChannelXueHuaFileOperations is the default instance', () {
    expect(initialPlatform, isA<MethodChannelXueHuaFileOperations>());
  });

  test('singleton instance', () {
    expect(
      identical(XueHuaFileOperations.instance, XueHuaFileOperations.instance),
      isTrue,
    );
  });

  test('PlatformFile.fromMap / hasBytes', () {
    final file = PlatformFile.fromMap({
      'name': 'x.bin',
      'size': 2,
      'path': '/x',
      'bytes': Uint8List.fromList([9, 8]),
      'identifier': 'id',
    });
    expect(file.name, 'x.bin');
    expect(file.hasBytes, isTrue);

    final empty = PlatformFile.fromMap({
      'name': 'empty.bin',
      'size': 0,
      'bytes': Uint8List(0),
    });
    expect(empty.hasBytes, isTrue);

    final metaOnly = PlatformFile.fromMap({
      'name': 'meta.bin',
      'size': 10,
      'bytes': null,
    });
    expect(metaOnly.hasBytes, isFalse);
  });

  group('camera capture', () {
    late MockXueHuaFileOperationsPlatform mock;
    setUp(() {
      mock = MockXueHuaFileOperationsPlatform();
      XueHuaFileOperationsPlatform.instance = mock;
    });

    test('capturePhoto delegates options to platform', () async {
      final file = await XueHuaFileOperations.instance.capturePhoto(
        preferredCamera: CameraFacing.front,
        maxWidth: 800,
        maxHeight: 600,
        imageQuality: 80,
      );
      expect(file?.name, 'photo.jpg');
      expect(mock.lastCapture, {
        'preferredCamera': CameraFacing.front,
        'maxWidth': 800.0,
        'maxHeight': 600.0,
        'imageQuality': 80,
      });
    });

    test('captureVideo delegates maxDuration to platform', () async {
      final file = await XueHuaFileOperations.instance.captureVideo(
        maxDuration: const Duration(seconds: 15),
      );
      expect(file?.name, 'clip.mp4');
      expect(mock.lastCapture?['maxDuration'], const Duration(seconds: 15));
      expect(mock.lastCapture?['preferredCamera'], CameraFacing.rear);
    });

    test(
      'capturePhoto rejects invalid arguments including NaN and Infinity',
      () {
        for (final call in <Future<Object?> Function()>[
          () => XueHuaFileOperations.instance.capturePhoto(maxWidth: -1),
          () => XueHuaFileOperations.instance.capturePhoto(maxHeight: -1),
          () =>
              XueHuaFileOperations.instance.capturePhoto(maxWidth: double.nan),
          () => XueHuaFileOperations.instance.capturePhoto(
            maxWidth: double.infinity,
          ),
          () =>
              XueHuaFileOperations.instance.capturePhoto(maxHeight: double.nan),
          () => XueHuaFileOperations.instance.capturePhoto(
            maxHeight: double.negativeInfinity,
          ),
          () => XueHuaFileOperations.instance.capturePhoto(imageQuality: 101),
          () => XueHuaFileOperations.instance.capturePhoto(imageQuality: -1),
        ]) {
          expect(
            call,
            throwsA(
              isA<FileOperationsException>().having(
                (e) => e.code,
                'code',
                ErrorCode.invalidArgs,
              ),
            ),
          );
        }
      },
    );

    test('capturePhoto allows 0 for maxWidth / maxHeight', () async {
      final file = await XueHuaFileOperations.instance.capturePhoto(
        maxWidth: 0,
        maxHeight: 0,
      );
      expect(file?.name, 'photo.jpg');
      expect(mock.lastCapture?['maxWidth'], 0.0);
      expect(mock.lastCapture?['maxHeight'], 0.0);
    });

    test('captureVideo rejects negative maxDuration with ms details', () {
      expect(
        () => XueHuaFileOperations.instance.captureVideo(
          maxDuration: const Duration(milliseconds: -500),
        ),
        throwsA(
          isA<FileOperationsException>()
              .having((e) => e.code, 'code', ErrorCode.invalidArgs)
              .having(
                (e) => (e.details as Map?)?['maxDurationMs'],
                'maxDurationMs',
                -500,
              ),
        ),
      );
    });

    test('retrieveLostCapture returns the empty result', () async {
      final lost = await XueHuaFileOperations.instance.retrieveLostCapture();
      expect(lost.isEmpty, isTrue);
    });
  });

  test('pickFile delegates to platform', () async {
    final fake = MockXueHuaFileOperationsPlatform();
    XueHuaFileOperationsPlatform.instance = fake;

    const options = MediaPickerOptions(
      mode: MediaPickerMode.custom,
      crossAxisCount: 4,
      showCameraTile: false,
    );
    final file = await XueHuaFileOperations.instance.pickFile(
      withData: true,
      type: FileType.media,
      mediaPickerOptions: options,
    );
    expect(file?.name, 'a.txt');
    expect(file?.hasBytes, isTrue);
    expect(fake.lastMediaPickerOptions, options);
  });

  test('pickFiles rejects invalid maxFiles', () async {
    expect(
      () => XueHuaFileOperations.instance.pickFiles(maxFiles: 0),
      throwsA(isA<FileOperationsException>()),
    );
  });

  test('pickFile / pickFiles reject invalid MediaPickerOptions', () {
    for (final call in <Future<Object?> Function()>[
      () => XueHuaFileOperations.instance.pickFile(
        mediaPickerOptions: const MediaPickerOptions(crossAxisCount: 1),
      ),
      () => XueHuaFileOperations.instance.pickFiles(
        mediaPickerOptions: const MediaPickerOptions(crossAxisCount: 7),
      ),
      () => XueHuaFileOperations.instance.pickFile(
        mediaPickerOptions: const MediaPickerOptions(
          theme: MediaPickerTheme(sheetCornerRadius: -1),
        ),
      ),
      () => XueHuaFileOperations.instance.pickFile(
        mediaPickerOptions: const MediaPickerOptions(
          theme: MediaPickerTheme(sheetCornerRadius: double.nan),
        ),
      ),
      () => XueHuaFileOperations.instance.pickFile(
        mediaPickerOptions: const MediaPickerOptions(
          theme: MediaPickerTheme(sheetCornerRadius: double.infinity),
        ),
      ),
      () => XueHuaFileOperations.instance.pickFiles(
        mediaPickerOptions: const MediaPickerOptions(
          theme: MediaPickerTheme(gridSpacing: -2),
        ),
      ),
      () => XueHuaFileOperations.instance.pickFiles(
        mediaPickerOptions: const MediaPickerOptions(
          theme: MediaPickerTheme(gridSpacing: double.nan),
        ),
      ),
      () => XueHuaFileOperations.instance.pickFiles(
        mediaPickerOptions: const MediaPickerOptions(
          theme: MediaPickerTheme(gridSpacing: double.infinity),
        ),
      ),
    ]) {
      expect(
        call,
        throwsA(
          isA<FileOperationsException>().having(
            (e) => e.code,
            'code',
            ErrorCode.invalidArgs,
          ),
        ),
      );
    }
  });

  test('saveFile requires bytes or sourcePath', () async {
    expect(
      () => XueHuaFileOperations.instance.saveFile(fileName: 'a.txt'),
      throwsA(isA<FileOperationsException>()),
    );
  });

  test('saveFile and saveToGallery reject invalid fileName', () {
    final bytes = Uint8List.fromList([1, 2, 3]);
    for (final badName in const [
      '',
      '   ',
      '.',
      '..',
      'sub/a.jpg',
      r'sub\a.jpg',
      '../a.jpg',
    ]) {
      expect(
        () => XueHuaFileOperations.instance.saveFile(
          fileName: badName,
          bytes: bytes,
        ),
        throwsA(
          isA<FileOperationsException>().having(
            (e) => e.code,
            'code',
            ErrorCode.invalidArgs,
          ),
        ),
      );
      expect(
        () => XueHuaFileOperations.instance.saveToGallery(
          fileName: badName,
          bytes: bytes,
          type: GalleryMediaType.image,
        ),
        throwsA(
          isA<FileOperationsException>().having(
            (e) => e.code,
            'code',
            ErrorCode.invalidArgs,
          ),
        ),
      );
    }
  });

  test('saveToGallery requires bytes or sourcePath', () async {
    expect(
      () => XueHuaFileOperations.instance.saveToGallery(fileName: 'a.jpg'),
      throwsA(
        isA<FileOperationsException>().having(
          (e) => e.code,
          'code',
          ErrorCode.invalidArgs,
        ),
      ),
    );
  });

  test('saveToGallery infers type and delegates', () async {
    final fake = MockXueHuaFileOperationsPlatform();
    XueHuaFileOperationsPlatform.instance = fake;

    final saved = await XueHuaFileOperations.instance.saveToGallery(
      fileName: 'shot.png',
      bytes: Uint8List.fromList([1, 2, 3]),
    );
    expect(saved.name, 'shot.png');
    expect(saved.path, '/tmp/shot.png');
  });

  test('saveToGallery rejects unknown extension without type', () async {
    expect(
      () => XueHuaFileOperations.instance.saveToGallery(
        fileName: 'notes.txt',
        bytes: Uint8List.fromList([1]),
      ),
      throwsA(
        isA<FileOperationsException>().having(
          (e) => e.code,
          'code',
          ErrorCode.invalidArgs,
        ),
      ),
    );
  });

  test('galleryPermissionStatus delegates to platform', () async {
    final fake = MockXueHuaFileOperationsPlatform();
    XueHuaFileOperationsPlatform.instance = fake;

    final status = await XueHuaFileOperations.instance
        .galleryPermissionStatus();
    expect(status, GalleryPermissionStatus.granted);
    expect(status.isGranted, isTrue);
    expect(status.canSave, isTrue);
  });

  test('requestGalleryPermission delegates forAlbum', () async {
    final fake = MockXueHuaFileOperationsPlatform();
    XueHuaFileOperationsPlatform.instance = fake;

    final limited = await XueHuaFileOperations.instance
        .requestGalleryPermission();
    expect(limited, GalleryPermissionStatus.limited);
    expect(limited.canSave, isTrue);

    final granted = await XueHuaFileOperations.instance
        .requestGalleryPermission(forAlbum: true);
    expect(granted.isGranted, isTrue);
  });

  test('openAppSettings delegates to platform', () async {
    final fake = MockXueHuaFileOperationsPlatform();
    XueHuaFileOperationsPlatform.instance = fake;

    await XueHuaFileOperations.instance.openAppSettings();
  });

  test('GalleryPermissionStatus parses wire names', () {
    expect(
      GalleryPermissionStatus.fromWireName('granted'),
      GalleryPermissionStatus.granted,
    );
    expect(
      GalleryPermissionStatus.fromWireName('permanentlyDenied'),
      GalleryPermissionStatus.permanentlyDenied,
    );
    expect(
      GalleryPermissionStatus.fromWireName('nope'),
      GalleryPermissionStatus.denied,
    );
  });
}
