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

describe('Android resume results', () => {
    let document, receive, dispatch;

    beforeEach(() => {
        const listeners = [];
        document = {
            addEventListener: (type, handler) => {
                if (type === 'resume') listeners.push(handler);
            }
        };
        const cordova = {
            platformVersion: '15.0.0',
            addDocumentEventHandler: () => ({}),
            fireDocumentEvent: (type, event) => {
                // Cordova takes the listener snapshot when the queued event fires.
                dispatch = () => listeners.slice().forEach(fn => fn(event));
            }
        };
        const exec = (callback, error, service, action) => {
            if (action === 'messageChannel') receive = callback;
        };
        exec.init = () => {};
        const modules = {
            cordova,
            'cordova/exec': exec,
            'cordova/modulemapper': { clobbers: () => {} },
            'cordova/channel': { onCordovaReady: { subscribe: fn => fn() } }
        };
        const module = { exports: {} };
        const source = path.join(__dirname, '../../../cordova-js-src/platform.js');
        vm.runInNewContext(fs.readFileSync(source, 'utf8'), { document, module, require: id => modules[id] });
        module.exports.bootstrap();
    });

    it('delivers a pending result once to each early, intervening and late listener', () => {
        const early = jasmine.createSpy('early');
        const intervening = jasmine.createSpy('intervening');
        const late = jasmine.createSpy('late');
        document.addEventListener('resume', early);
        receive({ action: 'resume', pendingResult: {} }, 'photo');
        document.addEventListener('resume', intervening);
        dispatch();
        document.addEventListener('resume', late);
        for (const listener of [early, intervening, late]) {
            expect(listener).toHaveBeenCalledTimes(1);
            expect(listener.calls.first().args[0].pendingResult.result).toBe('photo');
        }
    });

    it('does not replay an ordinary resume', () => {
        receive({ action: 'resume' });
        dispatch();
        const late = jasmine.createSpy('late');
        document.addEventListener('resume', late);
        expect(late).not.toHaveBeenCalled();
    });
});
