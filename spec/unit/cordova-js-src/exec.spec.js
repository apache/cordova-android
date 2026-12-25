/*
    Licensed to the Apache Software Foundation (ASF) under one
    or more contributor license agreements.  See the NOTICE file
    distributed with this work for additional information
    regarding copyright ownership.  The ASF licenses this file
    to you under the Apache License, Version 2.0 (the
    "License"); you may not use this file except in compliance
    with the License.  You may obtain a copy of the License at

        http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing,
    software distributed under the License is distributed on an
    "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
    KIND, either express or implied.  See the License for the
    specific language governing permissions and limitations
    under the License.
*/

const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

describe('Android bridge initialization', () => {
    let exec, prompt, schedule, ready, send;

    beforeEach(() => {
        prompt = jasmine.createSpy('prompt');
        schedule = jasmine.createSpy('setTimeout');
        send = jasmine.createSpy('exec');
        const listeners = [];
        ready = {
            subscribe: fn => listeners.push(fn),
            fire: jasmine.createSpy('fire').and.callFake(() => listeners.forEach(fn => fn()))
        };
        const noop = () => {};
        const modules = {
            cordova: { addWindowEventHandler: noop, callbackId: 1 },
            'cordova/channel': { onNativeReady: ready },
            'cordova/android/nativeapiprovider': {
                get: () => ({ exec: send }),
                setPreferPrompt: noop
            },
            'cordova/utils': { typeName: value => typeof value }
        };
        const module = {};
        const source = path.join(__dirname, '../../../cordova-js-src/exec.js');
        vm.runInNewContext(fs.readFileSync(source, 'utf8'), {
            module,
            require: id => modules[id],
            window: { addEventListener: noop },
            document: { addEventListener: noop },
            prompt,
            setTimeout: schedule
        });
        exec = module.exports;
    });

    it('initializes synchronously when the first reset has already run', () => {
        prompt.and.returnValue('42');
        exec.init();
        expect(ready.fire).toHaveBeenCalledTimes(1);
        expect(schedule).not.toHaveBeenCalled();
    });

    it('waits for the reset and forwards an early button registration once', () => {
        prompt.and.returnValues('pending', 'pending', '42');
        exec.init();
        exec(null, null, 'CoreAndroid', 'overrideBackbutton', [true]);
        schedule.calls.mostRecent().args[0]();
        expect(ready.fire).not.toHaveBeenCalled();
        expect(send).not.toHaveBeenCalled();
        schedule.calls.mostRecent().args[0]();
        expect(prompt).toHaveBeenCalledWith('waitForPageStart', 'gap_init:3');
        expect(ready.fire).toHaveBeenCalledTimes(1);
        expect(send).toHaveBeenCalledOnceWith(42, 'CoreAndroid', 'overrideBackbutton', 'CoreAndroid1', '[true]');
    });

    it('stops retrying if a custom client never forwards the callback', () => {
        prompt.and.returnValue('pending');
        exec.init();
        for (let i = 1; i < 10; i++) {
            schedule.calls.mostRecent().args[0]();
        }
        expect(schedule.calls.mostRecent().args[0]).toThrowError(/Timed out/);
        expect(schedule).toHaveBeenCalledTimes(10);
        expect(() => exec(null, null, 'CoreAndroid', 'show', [])).toThrowError(/without bridgeSecret/);
        expect(ready.fire).not.toHaveBeenCalled();
    });
});
