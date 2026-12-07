import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:xue_hua_file_operations/src/errors/error_code.dart';
import 'package:xue_hua_file_operations/src/errors/file_operations_exception.dart';
import 'package:xue_hua_file_operations/src/models/camera_facing.dart';
import 'package:xue_hua_file_operations/src/models/file_type.dart';
import 'package:xue_hua_file_operations/src/models/gallery_media_type.dart';
import 'package:xue_hua_file_operations/src/models/gallery_permission_status.dart';
import 'package:xue_hua_file_operations/src/models/media_picker_mode.dart';
import 'package:xue_hua_file_operations/src/models/media_picker_options.dart';
import 'package:xue_hua_file_operations/src/models/media_picker_strings.dart';
import 'package:xue_hua_file_operations/src/models/media_picker_theme.dart';
import 'package:xue_hua_file_operations/src/utils/media_resize.dart';
import 'package:xue_hua_file_operations/xue_hua_file_operations_method_channel.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  final platform = MethodChannelXueHuaFileOperations();
  const channel = MethodChannel('xue_hua_file_operations');

  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  test('capturePhoto encodes args and decodes map', () async {
    late MethodCall captured;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          captured = methodCall;
          return {
            'file': {
              'name': 'p.jpg',
              'size': 4,
              'path': '/tmp/p.jpg',
              'identifier': 'file:///tmp/p.jpg',
            },
          };
        });

    final file = await platform.capturePhoto(
      preferredCamera: CameraFacing.front,
      maxWidth: 640,
      imageQuality: 70,
      withData: true,
    );

    expect(captured.method, 'capturePhoto');
    final args = captured.arguments as Map;
    expect(args['preferredCamera'], 'front');
    expect(args['maxWidth'], 640.0);
    expect(args.containsKey('maxHeight'), isFalse);
    expect(args['imageQuality'], 70);
    expect(args['withData'], isTrue);
    expect(file?.name, 'p.jpg');
    expect(file?.path, '/tmp/p.jpg');
  });

  test(
    'captureVideo encodes maxDurationSeconds (ceil sub-second, omit zero); null means cancelled',
    () async {
      late MethodCall captured;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
            captured = methodCall;
            return null;
          });

      final file = await platform.captureVideo(
        maxDuration: const Duration(minutes: 1),
      );

      expect(captured.method, 'captureVideo');
      var args = captured.arguments as Map;
      expect(args['maxDurationSeconds'], 60);
      expect(args['preferredCamera'], 'rear');
      expect(file, isNull);

      await platform.captureVideo(
        maxDuration: const Duration(microseconds: 1),
      );
      args = captured.arguments as Map;
      expect(args['maxDurationSeconds'], 1);

      await platform.captureVideo(
        maxDuration: const Duration(microseconds: 500),
      );
      args = captured.arguments as Map;
      expect(args['maxDurationSeconds'], 1);

      await platform.captureVideo(
        maxDuration: const Duration(milliseconds: 500),
      );
      args = captured.arguments as Map;
      expect(args['maxDurationSeconds'], 1);

      await platform.captureVideo(
        maxDuration: const Duration(milliseconds: 1500),
      );
      args = captured.arguments as Map;
      expect(args['maxDurationSeconds'], 2);

      await platform.captureVideo(maxDuration: Duration.zero);
      args = captured.arguments as Map;
      expect(args.containsKey('maxDurationSeconds'), isFalse);
    },
  );

  test('capturePhoto maps unsupported PlatformException', () async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          throw PlatformException(code: 'unsupported', message: 'no camera');
        });

    expect(
      () => platform.capturePhoto(),
      throwsA(
        isA<FileOperationsException>().having(
          (e) => e.code,
          'code',
          ErrorCode.unsupported,
        ),
      ),
    );
  });

  test(
    'retrieveLostCapture decodes recovered capture and empty result',
    () async {
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
            return {
              'files': [
                {'name': 'l.mp4', 'size': 9, 'path': '/tmp/l.mp4'},
              ],
              'type': 'video',
            };
          });
      final lost = await platform.retrieveLostCapture();
      expect(lost.isEmpty, isFalse);
      expect(lost.type, GalleryMediaType.video);
      expect(lost.files.single.name, 'l.mp4');

      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(
            channel,
            (MethodCall methodCall) async => null,
          );
      expect((await platform.retrieveLostCapture()).isEmpty, isTrue);

      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
            return {
              'files': [],
              'type': 'image',
              'errorCode': 'io_error',
              'errorMessage': 'bad',
            };
          });
      final failed = await platform.retrieveLostCapture();
      expect(failed.exception?.code, ErrorCode.ioError);
    },
  );

  test('media resize helpers', () {
    expect(mediaResizeNeeded(null, null, null), isFalse);
    expect(mediaResizeNeeded(100, null, null), isTrue);
    expect(mediaResizeNeeded(100, null, 150), isTrue);
    expect(mediaResizeNeeded(0, null, null), isFalse);
    expect(mediaResizeNeeded(double.nan, double.infinity, null), isFalse);
    expect(mediaResizeNeeded(null, null, 50), isTrue);
    expect(mediaResizeNeeded(null, null, 150), isFalse);
    expect(downScaledSize(4000, 3000, 1000, null), (1000, 750));
    expect(downScaledSize(4000, 3000, 1000, 300), (400, 300));
    expect(downScaledSize(400, 300, 1000, 1000), (400, 300));
    expect(downScaledSize(400, 300, null, null), (400, 300));
    expect(downScaledSize(400, 300, 0, double.nan), (400, 300));
  });

  test('pickFile encodes args and decodes map', () async {
    late MethodCall captured;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          captured = methodCall;
          return {
            'file': {
              'name': 'a.txt',
              'size': 1,
              'path': '/tmp/a.txt',
              'bytes': null,
              'identifier': 'file:///tmp/a.txt',
            },
          };
        });

    final file = await platform.pickFile(
      withData: true,
      dialogTitle: 'Pick one',
      type: FileType.custom,
      allowedExtensions: const ['txt'],
      allowedMimeTypes: const ['text/plain'],
    );

    expect(captured.method, 'pickFile');
    final args = captured.arguments as Map;
    expect(args['withData'], isTrue);
    expect(args['dialogTitle'], 'Pick one');
    expect(args['type'], 'custom');
    expect(args['allowedExtensions'], ['txt']);
    expect(args['allowedMimeTypes'], ['text/plain']);
    expect(args.containsKey('maxFiles'), isFalse);

    expect(file?.name, 'a.txt');
    expect(file?.path, '/tmp/a.txt');
    expect(file?.identifier, 'file:///tmp/a.txt');
  });

  test('pickFiles encodes maxFiles and decodes list', () async {
    late MethodCall captured;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          captured = methodCall;
          return {
            'files': [
              {
                'name': 'a.txt',
                'size': 1,
                'path': '/tmp/a.txt',
                'bytes': null,
                'identifier': 'id-a',
              },
              {
                'name': 'b.txt',
                'size': 2,
                'path': '/tmp/b.txt',
                'bytes': Uint8List.fromList([1, 2]),
                'identifier': 'id-b',
              },
            ],
          };
        });

    final files = await platform.pickFiles(maxFiles: 3, withData: false);
    expect(captured.method, 'pickFiles');
    expect((captured.arguments as Map)['maxFiles'], 3);
    expect(files, hasLength(2));
    expect(files?[0].name, 'a.txt');
    expect(files?[1].hasBytes, isTrue);
  });

  test('pickFiles encodes MediaPickerOptions theme and strings', () async {
    late MethodCall captured;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          captured = methodCall;
          return null;
        });

    await platform.pickFiles(
      type: FileType.media,
      maxFiles: 9,
      mediaPickerOptions: const MediaPickerOptions(
        mode: MediaPickerMode.custom,
        showCameraTile: false,
        allowOpenInOtherApp: false,
        crossAxisCount: 4,
        initialExpanded: true,
        enablePreview: true,
        theme: MediaPickerTheme(
          brightness: Brightness.dark,
          primaryColor: Color(0xFF3390EC),
          backgroundColor: Color(0xFF1C1C1E),
          sheetCornerRadius: 24.0,
          gridSpacing: 3.0,
        ),
        strings: MediaPickerStrings(
          galleryTitle: '相册',
          allMedia: '所有媒体',
          done: '发送',
        ),
      ),
    );

    final args = captured.arguments as Map;
    final opts = args['mediaPickerOptions'] as Map;
    expect(opts['mode'], 'custom');
    expect(opts['showCameraTile'], isFalse);
    expect(opts['allowOpenInOtherApp'], isFalse);
    expect(opts['crossAxisCount'], 4);
    expect(opts['initialExpanded'], isTrue);
    expect(opts['enablePreview'], isTrue);
    final theme = opts['theme'] as Map;
    expect(theme['brightness'], 'dark');
    expect(theme['primaryColor'], const Color(0xFF3390EC).toARGB32());
    expect(theme['backgroundColor'], const Color(0xFF1C1C1E).toARGB32());
    expect(theme['sheetCornerRadius'], 24.0);
    expect(theme['gridSpacing'], 3.0);
    final strings = opts['strings'] as Map;
    expect(strings['galleryTitle'], '相册');
    expect(strings['allMedia'], '所有媒体');
    expect(strings['done'], '发送');
  });

  test('pickFiles maps PlatformException to FileOperationsException', () async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          throw PlatformException(
            code: 'too_many_files',
            message: 'too many',
            details: {'selected': 5, 'maxFiles': 2},
          );
        });

    expect(
      () => platform.pickFiles(maxFiles: 2),
      throwsA(
        isA<FileOperationsException>().having(
          (e) => e.code,
          'code',
          ErrorCode.tooManyFiles,
        ),
      ),
    );
  });

  test('pickDirectory encodes and decodes', () async {
    late MethodCall captured;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          captured = methodCall;
          return {
            'path': '/tmp/dir',
            'name': 'dir',
            'identifier': 'file:///tmp/dir',
          };
        });

    final dir = await platform.pickDirectory(dialogTitle: 'Folders');
    expect(captured.method, 'pickDirectory');
    expect((captured.arguments as Map)['dialogTitle'], 'Folders');
    expect(dir?.path, '/tmp/dir');
    expect(dir?.name, 'dir');
    expect(dir?.identifier, 'file:///tmp/dir');
  });

  test('saveFile encodes prefer-bytes args and decodes', () async {
    late MethodCall captured;
    final bytes = Uint8List.fromList([9, 8, 7]);
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          captured = methodCall;
          return {'path': '/tmp/out.bin', 'name': 'out.bin'};
        });

    final saved = await platform.saveFile(
      fileName: 'out.bin',
      bytes: bytes,
      sourcePath: '/tmp/ignored.bin',
      allowedExtensions: const ['bin'],
      dialogTitle: 'Save',
    );

    expect(captured.method, 'saveFile');
    final args = captured.arguments as Map;
    expect(args['fileName'], 'out.bin');
    expect(args['bytes'], bytes);
    expect(args['sourcePath'], '/tmp/ignored.bin');
    expect(args['allowedExtensions'], ['bin']);
    expect(args['dialogTitle'], 'Save');
    expect(saved?.name, 'out.bin');
    expect(saved?.path, '/tmp/out.bin');
  });

  test('saveToGallery encodes args and decodes', () async {
    late MethodCall captured;
    final bytes = Uint8List.fromList([9, 8, 7]);
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          captured = methodCall;
          return {
            'name': 'shot.jpg',
            'path': null,
            'identifier': 'content://media/external/images/media/1',
          };
        });

    final saved = await platform.saveToGallery(
      fileName: 'shot.jpg',
      bytes: bytes,
      sourcePath: '/tmp/shot.jpg',
      type: GalleryMediaType.image,
      albumName: 'XueHua',
    );

    expect(captured.method, 'saveToGallery');
    final args = captured.arguments as Map;
    expect(args['fileName'], 'shot.jpg');
    expect(args['bytes'], bytes);
    expect(args['sourcePath'], '/tmp/shot.jpg');
    expect(args['type'], 'image');
    expect(args['albumName'], 'XueHua');
    expect(saved.name, 'shot.jpg');
    expect(saved.path, isNull);
    expect(saved.identifier, 'content://media/external/images/media/1');
  });

  test('galleryPermissionStatus encodes forAlbum and decodes', () async {
    late MethodCall captured;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          captured = methodCall;
          return 'limited';
        });

    final status = await platform.galleryPermissionStatus(forAlbum: true);
    expect(captured.method, 'galleryPermissionStatus');
    expect((captured.arguments as Map)['forAlbum'], isTrue);
    expect(status, GalleryPermissionStatus.limited);
  });

  test('requestGalleryPermission decodes permanentlyDenied', () async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          return 'permanentlyDenied';
        });

    final status = await platform.requestGalleryPermission();
    expect(status.isPermanentlyDenied, isTrue);
  });

  test('openAppSettings invokes channel', () async {
    late MethodCall captured;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          captured = methodCall;
          return true;
        });

    await platform.openAppSettings();
    expect(captured.method, 'openAppSettings');
  });

  test('openFile encodes path and identifier', () async {
    late MethodCall captured;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          captured = methodCall;
          return true;
        });

    await platform.openFile(path: '/tmp/a.txt', identifier: 'id-a');
    expect(captured.method, 'openFile');
    final args = captured.arguments as Map;
    expect(args['path'], '/tmp/a.txt');
    expect(args['identifier'], 'id-a');
  });

  test('cancel returns null', () async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (MethodCall methodCall) async {
          return null;
        });

    expect(await platform.pickFile(), isNull);
    expect(await platform.pickFiles(), isNull);
    expect(await platform.pickDirectory(), isNull);
    expect(await platform.saveFile(fileName: 'x', bytes: Uint8List(0)), isNull);
  });
}
